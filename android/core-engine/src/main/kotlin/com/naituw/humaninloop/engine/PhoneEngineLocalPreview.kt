package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.PreviewData
import com.naituw.humaninloop.protocol.PreviewEnd
import com.naituw.humaninloop.protocol.PreviewStart
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.transport.DirectConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.math.ceil

private const val PAGE_READY_TIMEOUT_MS = 10_000L
private const val BROKER_PUBLISH_RATE_PER_SEC = 6.0
private const val BROKER_PUBLISH_BURST = 10.0

internal class PageSession(
    val id: String,
    val broker: Boolean,
    val output: Channel<LocalPreviewChannel.Event>,
) {
    var ready: Boolean = false
    var received: Long = 0L
    var sent: Long = 0L
    var bytes: Long = 0L
    var readyTimer: Job? = null
}

internal class BrokerRateBucket(private val nowMs: () -> Long) {
    private var tokens = BROKER_PUBLISH_BURST
    private var lastMs = nowMs()

    fun takeDelayMs(): Long {
        val now = nowMs()
        val elapsedSec = ((now - lastMs).coerceAtLeast(0L)) / 1000.0
        lastMs = now
        tokens = minOf(BROKER_PUBLISH_BURST, tokens + elapsedSec * BROKER_PUBLISH_RATE_PER_SEC)
        return if (tokens >= 1.0) {
            tokens -= 1.0
            0L
        } else {
            val deficit = 1.0 - tokens
            tokens = 0.0
            ceil((deficit / BROKER_PUBLISH_RATE_PER_SEC) * 1000.0).toLong().coerceAtLeast(1L)
        }
    }
}

internal suspend fun PhoneEngine.openLocalPreviewImpl(macId: String, broker: Boolean): LocalPreviewChannel {
    val directMac = mutex.withLock {
        if (isDirectMac(macId)) {
            if (broker) throw LocalPreviewException.Unsupported()
            connectDirectPeer(macId)
            true
        } else {
            false
        }
    }

    if (!broker) {
        val directReady = if (directMac) {
            ensureDirectPeerReady(macId)
        } else {
            ensureDirectAccel(macId)
        }
        if (!directReady) throw LocalPreviewException.NoDirectPath()
    }

    return mutex.withLock {
        val mac = macs[macId] ?: throw IOException("Computer is offline")
        if (!mac.online || mac.sync != PhoneEngine.SyncPhase.SYNCED) throw IOException("Computer is offline")
        if (!mac.caps.localTransfer || !mac.caps.binary) {
            throw LocalPreviewException.Unsupported()
        }
        if (!broker && !hasActiveDirectLink(macId)) {
            throw LocalPreviewException.NoDirectPath()
        }
        finishPageLocked(macId)
        val id = Bytes.newId()
        val output = Channel<LocalPreviewChannel.Event>(capacity = 64)
        val page = PageSession(id = id, broker = broker, output = output)
        pages[macId] = page
        page.readyTimer = scope.launch {
            delay(PAGE_READY_TIMEOUT_MS)
            mutex.withLock { stopPageLocked(macId, id) }
            sendPreviewEnd(macId, id, broker)
        }
        scope.launch {
            val sent = if (broker) {
                sendTyped(PreviewStart.serializer(), PreviewStart(id = id, broker = true), macId)
            } else {
                sendTyped(PreviewStart.serializer(), PreviewStart(id = id, broker = false), macId)
            }
            if (!sent) {
                mutex.withLock { finishPageLocked(macId, id) }
            }
        }
        LocalPreviewChannel(
            events = output,
            send = { data -> sendPageData(macId, id, data) },
            close = {
                mutex.withLock { stopPageLocked(macId, id) }
                sendPreviewEnd(macId, id, broker)
            },
        )
    }
}

internal suspend fun PhoneEngine.ensureDirectPeerReady(macId: String): Boolean {
    repeat(40) {
        if (mutex.withLock { directPeers[macId]?.connection != null }) return true
        delay(100)
    }
    return mutex.withLock { directPeers[macId]?.connection != null }
}

internal suspend fun PhoneEngine.ensureDirectAccel(macId: String): Boolean {
    mutex.withLock { maybeStartDirectAccelLocked(macId, explicit = true) }
    repeat(40) {
        val status = mutex.withLock {
            val accel = directAccel[macId]
            when {
                accel?.connection != null -> true
                accel == null -> false
                else -> null
            }
        }
        if (status != null) return status
        delay(100)
    }
    return mutex.withLock { directAccel[macId]?.connection != null }
}

internal suspend fun PhoneEngine.readyPage(macId: String, id: String) {
    mutex.withLock {
        val page = pages[macId] ?: return
        if (page.id != id || page.ready) return
        page.readyTimer?.cancel()
        page.readyTimer = null
        page.ready = true
        page.output.trySend(LocalPreviewChannel.Event.Ready)
    }
}

internal suspend fun PhoneEngine.finishPage(macId: String, id: String? = null) {
    mutex.withLock { finishPageLocked(macId, id) }
}

internal fun PhoneEngine.finishPageLocked(macId: String, id: String? = null) {
    val page = pages[macId] ?: return
    if (id != null && page.id != id) return
    page.readyTimer?.cancel()
    page.readyTimer = null
    pages.remove(macId)
    page.output.close()
}

internal fun PhoneEngine.finishAllPagesLocked() {
    for (id in pages.keys.toList()) finishPageLocked(id)
}

internal fun PhoneEngine.stopPageLocked(macId: String, id: String) {
    val page = pages[macId] ?: return
    if (page.id != id) return
    finishPageLocked(macId, id)
}

internal suspend fun PhoneEngine.sendPreviewEnd(macId: String, id: String, broker: Boolean) {
    sendTyped(PreviewEnd.serializer(), PreviewEnd(id = id), macId)
}

internal suspend fun PhoneEngine.receivePage(
    macId: String,
    head: PreviewData,
    data: ByteArray?,
    fromBroker: Boolean,
    wireBytes: Int,
) {
    val stop = mutex.withLock {
        val page = pages[macId] ?: return
        if (page.id != head.id) return
        if (page.broker != fromBroker || !page.ready || data == null) {
            finishPageLocked(macId, page.id)
            return@withLock true
        }
        if (head.seq < page.received) return
        if (head.seq != page.received || !page.output.trySend(LocalPreviewChannel.Event.Data(data)).isSuccess) {
            finishPageLocked(macId, page.id)
            return@withLock true
        }
        page.received += 1L
        if (page.broker) {
            page.bytes += wireBytes.toLong() * 2L
            page.output.trySend(LocalPreviewChannel.Event.Usage(page.bytes))
        }
        false
    }
    if (stop) sendPreviewEnd(macId, head.id, fromBroker)
}

private suspend fun PhoneEngine.sendPageData(macId: String, id: String, data: ByteArray): Boolean {
    if (data.size > Wire.ASSET_CHUNK_BYTES) return false
    val prepared = mutex.withLock {
        val page = pages[macId] ?: return@withLock null
        if (page.id != id || !page.ready) return@withLock null
        val mac = macs[macId] ?: return@withLock null
        if (!mac.online || mac.sync != PhoneEngine.SyncPhase.SYNCED || !mac.caps.binary) return@withLock null
        val user = topicUserFor(macId) ?: return@withLock null
        val topic = Wire.topicUp(user, macId)
        val seq = page.sent
        page.sent += 1L
        val head = Plain.blobHeader(PreviewData.serializer(), PreviewData(id = id, seq = seq), nowMs = clock.nowMs())
        val frame = AhEnvelope.sealBlob(
            key = mac.record.p2mKey,
            scope = EnvelopeScope.Topic(topic),
            sender = storage.phoneId(),
            kid = Wire.KID_PAIR,
            head = head,
            bytes = data,
        ) ?: return@withLock null
        if (!page.broker) {
            val conn = if (mac.record.isDirect) directPeers[macId]?.connection else directAccel[macId]?.connection
            if (conn == null) return@withLock null
            PreparedPageSend.Direct(conn, frame, isDirectPeer = mac.record.isDirect)
        } else {
            PreparedPageSend.Broker(topic, frame, previewBrokerBucket.takeDelayMs())
        }
    } ?: return false

    return when (prepared) {
        is PreparedPageSend.Direct -> {
            try {
                prepared.conn.sendFrame(prepared.frame, priority = false)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
        is PreparedPageSend.Broker -> {
            if (prepared.delayMs > 0L) delay(prepared.delayMs)
            val published = mutex.withLock {
                val page = pages[macId] ?: return@withLock false
                page.id == id && page.broker
            } && connection.publish(prepared.topic, prepared.frame, pace = false)
            if (published) {
                mutex.withLock {
                    val page = pages[macId] ?: return@withLock
                    if (page.id == id && page.broker) {
                        page.bytes += prepared.frame.size.toLong() * 2L
                        page.output.trySend(LocalPreviewChannel.Event.Usage(page.bytes))
                    }
                }
            }
            published
        }
    }
}

private sealed interface PreparedPageSend {
    class Direct(
        val conn: DirectConnection,
        val frame: ByteArray,
        val isDirectPeer: Boolean,
    ) : PreparedPageSend

    class Broker(
        val topic: String,
        val frame: ByteArray,
        val delayMs: Long,
    ) : PreparedPageSend
}
