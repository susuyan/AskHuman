package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.DirectOffer
import com.naituw.humaninloop.protocol.DirectRequest
import com.naituw.humaninloop.protocol.EnvelopeException
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.HelloAck
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.PairDone
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WireMessage
import com.naituw.humaninloop.transport.DirectConnection
import com.naituw.humaninloop.transport.DirectDialTarget
import com.naituw.humaninloop.transport.directDialTargets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

private const val DIRECT_AUTH_TIMEOUT_MS = 3_000L
private const val DIRECT_PAIR_RETRY_DELAY_MS = 1_500L
private const val DIRECT_OFFER_TIMEOUT_MS = 3_000L

internal class DirectPeerRuntime(val macId: String) {
    var connection: DirectConnection? = null
    var readerJob: Job? = null
    var dialJob: Job? = null
    var retryJob: Job? = null
    var lastError: String? = null
}

internal class DirectAccelRuntime(val macId: String, val linkId: String) {
    var connection: DirectConnection? = null
    var readerJob: Job? = null
    var dialJob: Job? = null
    var offerTimer: Job? = null
}

internal fun PhoneEngine.isDirectMac(macId: String): Boolean =
    macs[macId]?.record?.isDirect == true || candidate?.record?.macId == macId && candidate?.record?.isDirect == true

internal fun PhoneEngine.hasDirectMacsLocked(): Boolean =
    macs.values.any { it.record.isDirect } || candidate?.record?.isDirect == true || pairingSession?.code?.isDirect == true

internal fun PhoneEngine.topicUserFor(macId: String): String? =
    if (isDirectMac(macId)) Wire.DIRECT_USER else activeBrokerSettingsLocked()?.username

internal fun shouldKeepOnBroker(plain: Plain): Boolean = when (plain.t) {
    Hello.TYPE, DirectRequest.TYPE, PairDone.TYPE, "unpair",
    "push.ack", "push.probe.ack", "push.register", "push.unregister", "push.probe",
    -> true
    else -> false
}

internal fun PhoneEngine.startDirectPeersLocked() {
    for (macId in macs.keys.toList()) {
        if (macs[macId]?.record?.isDirect == true) connectDirectPeer(macId)
    }
    candidate?.record?.takeIf { it.isDirect }?.let { connectDirectPeer(it.macId) }
}

internal fun PhoneEngine.connectDirectPeer(macId: String) {
    val record = macs[macId]?.record ?: candidate?.record?.takeIf { it.macId == macId } ?: return
    if (!record.isDirect) return
    val peer = directPeers.getOrPut(macId) { DirectPeerRuntime(macId) }
    if (peer.connection != null || peer.dialJob != null) return
    val targets = directDialTargets(record.directPort, record.directFixedHost, record.directHosts)
    if (targets.isEmpty()) {
        peer.lastError = "No reachable direct address"
        scheduleDirectRetry(macId)
        return
    }
    peer.dialJob = scope.launch {
        val result = directDialer.dial(targets, allowLoopback = config.allowPlainLoopback)
        mutex.withLock {
            if (directPeers[macId] !== peer) {
                result?.connection?.close()
                return@withLock
            }
            peer.dialJob = null
            if (result == null) {
                scheduleDirectRetry(macId)
                return@withLock
            }
            installDirectConnectionLocked(macId, result.connection, result.target, pairing = false)
        }
        if (result != null) sendHello(macId, attempt = 1)
    }
}

internal fun PhoneEngine.dialDirectPairingLocked() {
    val session = pairingSession ?: return
    if (!session.code.isDirect || session.requestSent) return
    pairingDirectJob?.cancel()
    pairingDirectJob = scope.launch {
        while (isActive) {
            val code = mutex.withLock { pairingSession?.takeIf { it === session }?.code } ?: return@launch
            val targets = directDialTargets(code.dp, code.df, code.dh)
            val dialed = if (targets.isEmpty()) null else directDialer.dial(targets, allowLoopback = config.allowPlainLoopback)
            if (dialed == null) {
                delay(DIRECT_PAIR_RETRY_DELAY_MS)
                continue
            }
            val payload = mutex.withLock {
                if (pairingSession !== session || session.requestSent) {
                    dialed.connection.close()
                    return@launch
                }
                pairingDirectConnection?.close()
                pairingDirectConnection = dialed.connection
                session.buildPairRequest(config.deviceName, config.appVersion, clock.nowMs())
            }
            try {
                dialed.connection.sendFrame(payload, priority = true)
            } catch (_: Exception) {
                mutex.withLock {
                    if (pairingSession === session) session.markRequestUnsent()
                }
                dialed.connection.close()
                delay(DIRECT_PAIR_RETRY_DELAY_MS)
                continue
            }
            try {
                while (isActive) {
                    val frame = dialed.connection.readFrame() ?: break
                    handleDirectPairFrame(session, frame)
                    val done = mutex.withLock { pairingSession !== session || candidate != null }
                    if (done) {
                        mutex.withLock {
                            val macId = candidate?.record?.macId ?: session.macId
                            if (candidate?.record?.isDirect == true) {
                                pairingDirectConnection = null
                                installDirectConnectionLocked(macId, dialed.connection, dialed.target, pairing = true)
                            }
                        }
                        evaluateHello(mutex.withLock { candidate?.record?.macId ?: session.macId })
                        return@launch
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Retry another dial below.
            }
            mutex.withLock {
                if (pairingDirectConnection === dialed.connection) pairingDirectConnection = null
            }
            dialed.connection.close()
            delay(DIRECT_PAIR_RETRY_DELAY_MS)
        }
    }
}

private suspend fun PhoneEngine.handleDirectPairFrame(session: PairingSession, payload: ByteArray) {
    val downTopic = Wire.topicDown(Wire.DIRECT_USER, storage.phoneId())
    mutex.withLock {
        if (pairingSession !== session) return
    }
    handlePairTopicMessage(session, payload)
    handlePairAcceptCandidate(session, downTopic, payload)
}

internal fun PhoneEngine.installDirectConnectionLocked(
    macId: String,
    connection: DirectConnection,
    target: DirectDialTarget,
    pairing: Boolean,
) {
    val peer = directPeers.getOrPut(macId) { DirectPeerRuntime(macId) }
    peer.readerJob?.cancel()
    peer.connection?.takeIf { it !== connection }?.close()
    peer.connection = connection
    peer.lastError = null
    handshakeMac(macId)?.directOnline = true
    connection.setBackgroundKeepalive(!uiForeground && serviceActive)
    peer.readerJob = scope.launch {
        try {
            while (isActive) {
                val frame = connection.readFrame() ?: break
                receiveDirectFrame(macId, frame)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
        mutex.withLock { onDirectPeerLostLocked(macId, connection) }
    }
    if (!pairing) {
        // Hello is sent by the dialer after the mutex is released.
    }
}

internal suspend fun PhoneEngine.receiveDirectFrame(macId: String, payload: ByteArray) {
    val user = Wire.DIRECT_USER
    val frame = try {
        WireCodec.parseFrame(payload)
    } catch (_: EnvelopeException) {
        return
    }
    if (frame.sender != macId) return
    val sender = mutex.withLock { handshakeMac(macId) } ?: return
    val opened = try {
        WireCodec.openMessage(frame, sender.record.m2pKey, EnvelopeScope.Topic(Wire.topicDown(user, storage.phoneId())))
    } catch (_: EnvelopeException) {
        return
    }
    val plain = when (opened) {
        is OpenedMessage.Message -> opened.plain
        is OpenedMessage.Blob -> opened.head
    }
    val blobBytes = (opened as? OpenedMessage.Blob)?.bytes
    val accepted = mutex.withLock {
        if (handshakeMac(macId) !== sender) return
        sender.replay.checkAndInsert(plain.i, plain.ts, clock.nowMs())
    }
    if (accepted != ReplayTable.Result.ACCEPTED) return
    dispatchMacMessage(macId, plain, blobBytes, fromDirect = true)
}

internal fun PhoneEngine.onDirectPeerLostLocked(macId: String, connection: DirectConnection) {
    val peer = directPeers[macId] ?: return
    if (peer.connection !== connection) return
    peer.readerJob?.cancel()
    peer.readerJob = null
    peer.connection = null
    handshakeMac(macId)?.directOnline = false
    connection.close()
    if (macs[macId]?.record?.isDirect == true) scheduleDirectRetry(macId)
}

internal fun PhoneEngine.scheduleDirectRetry(macId: String) {
    val peer = directPeers.getOrPut(macId) { DirectPeerRuntime(macId) }
    peer.retryJob?.cancel()
    peer.retryJob = scope.launch {
        delay(2_000L)
        mutex.withLock {
            if (directPeers[macId] === peer) {
                peer.retryJob = null
                connectDirectPeer(macId)
            }
        }
    }
}

internal suspend fun PhoneEngine.sendDirectPlain(plain: Plain, macId: String, forceJson: Boolean): Boolean {
    val sealed = mutex.withLock {
        val rt = handshakeMac(macId) ?: return false
        val user = topicUserFor(macId) ?: return false
        val topic = Wire.topicUp(user, macId)
        val wire = WireCodec.sealPlain(
            plain = plain,
            key = rt.record.p2mKey,
            scope = EnvelopeScope.Topic(topic),
            sender = storage.phoneId(),
            kid = Wire.KID_PAIR,
            peerSupportsBinary = !forceJson && rt.takesBinary,
        )
        val conn = when {
            rt.record.isDirect -> directPeers[macId]?.connection
            !shouldKeepOnBroker(plain) -> directAccel[macId]?.connection
            else -> null
        } ?: return false
        Triple(conn, wire, rt.record.isDirect)
    }
    return try {
        sealed.first.sendFrame(sealed.second, priority = true)
        true
    } catch (_: Exception) {
        if (!sealed.third) {
            val closedId = mutex.withLock {
                if (directAccel[macId]?.connection === sealed.first) {
                    dropDirectAccelLocked(macId, markUnreachable = true)?.also { publishLocked() }
                } else {
                    null
                }
            }
            if (closedId != null) {
                scope.launch {
                    sendTyped(DirectRequest.serializer(), DirectRequest(id = closedId, close = true), macId)
                }
            }
        }
        false
    }
}

internal fun PhoneEngine.rememberDirectEndpointLocked(macId: String, ack: HelloAck) {
    val rt = handshakeMac(macId) ?: return
    val hosts = ack.directHosts ?: return
    val port = ack.directPort ?: return
    if (port !in 1..65535) return
    rt.record = rt.record.copy(
        directHosts = hosts,
        directPort = port,
        directFixedHost = ack.directFixedHost ?: rt.record.directFixedHost,
    )
    storage.savePairing(rt.record)
}

internal fun PhoneEngine.maybeStartDirectAccelLocked(macId: String, explicit: Boolean = false) {
    val rt = macs[macId] ?: return
    if (rt.record.isDirect || (!explicit && !uiForeground)) return
    if (!rt.online || !rt.isHandshaken) return
    if (!rt.caps.localTransfer || !rt.caps.binary) return
    if (explicit) {
        directAccelUnreachable.remove(macId)
    } else if (macId in directAccelUnreachable) {
        return
    }
    if (directAccel[macId] != null) return
    val linkId = com.naituw.humaninloop.crypto.Bytes.newId()
    val runtime = DirectAccelRuntime(macId, linkId)
    directAccel[macId] = runtime
    runtime.offerTimer = scope.launch {
        delay(DIRECT_OFFER_TIMEOUT_MS)
        mutex.withLock {
            if (directAccel[macId] === runtime && runtime.connection == null) {
                directAccel.remove(macId)
                directAccelUnreachable.add(macId)
            }
        }
    }
    scope.launch {
        val sent = sendTyped(DirectRequest.serializer(), DirectRequest(id = linkId), macId)
        if (!sent) {
            mutex.withLock {
                if (directAccel[macId] === runtime && runtime.connection == null) {
                    runtime.offerTimer?.cancel()
                    directAccel.remove(macId)
                }
            }
        }
    }
}

internal suspend fun PhoneEngine.handleDirectOffer(macId: String, offer: DirectOffer) {
    val runtime = mutex.withLock {
        directAccel[macId]?.takeIf { it.linkId == offer.id && it.dialJob == null && it.connection == null }
    } ?: return
    runtime.dialJob = scope.launch {
        val dialed = directDialer.dialOffer(offer, allowLoopback = config.allowPlainLoopback)
        mutex.withLock {
            if (directAccel[macId] !== runtime) {
                dialed?.connection?.close()
                return@withLock
            }
            runtime.offerTimer?.cancel()
            if (dialed == null) {
                directAccel.remove(macId)
                directAccelUnreachable.add(macId)
                publishLocked()
                return@withLock
            }
            directAccelUnreachable.remove(macId)
            runtime.connection = dialed.connection
            publishLocked()
            runtime.readerJob = scope.launch {
                try {
                    while (isActive) {
                        val frame = dialed.connection.readFrame() ?: break
                        receiveAccelFrame(macId, frame)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                }
                val notifyClose = mutex.withLock {
                    if (directAccel[macId] === runtime) {
                        dropDirectAccelLocked(macId, markUnreachable = true)
                        publishLocked()
                        subscribed
                    } else {
                        false
                    }
                }
                if (notifyClose) {
                    sendTyped(DirectRequest.serializer(), DirectRequest(id = runtime.linkId, close = true), macId)
                }
            }
        }
    }
}

internal suspend fun PhoneEngine.receiveAccelFrame(macId: String, payload: ByteArray) {
    val user = mutex.withLock { activeBrokerSettingsLocked()?.username } ?: return
    val frame = try {
        WireCodec.parseFrame(payload)
    } catch (_: EnvelopeException) {
        return
    }
    if (frame.sender != macId) return
    val sender = mutex.withLock { handshakeMac(macId) } ?: return
    val opened = try {
        WireCodec.openMessage(frame, sender.record.m2pKey, EnvelopeScope.Topic(Wire.topicDown(user, storage.phoneId())))
    } catch (_: EnvelopeException) {
        return
    }
    val plain = when (opened) {
        is OpenedMessage.Message -> opened.plain
        is OpenedMessage.Blob -> opened.head
    }
    val blobBytes = (opened as? OpenedMessage.Blob)?.bytes
    val accepted = mutex.withLock {
        if (handshakeMac(macId) !== sender) return
        sender.replay.checkAndInsert(plain.i, plain.ts, clock.nowMs())
    }
    if (accepted != ReplayTable.Result.ACCEPTED) return
    dispatchMacMessage(macId, plain, blobBytes, fromDirect = true)
}

internal fun PhoneEngine.dropDirectAccelLocked(macId: String, markUnreachable: Boolean = false): String? {
    val accel = directAccel.remove(macId) ?: return null
    accel.offerTimer?.cancel()
    accel.dialJob?.cancel()
    accel.readerJob?.cancel()
    accel.connection?.close()
    if (markUnreachable) {
        directAccelUnreachable.add(macId)
    }
    if (pages[macId]?.broker == false) {
        finishPageLocked(macId)
    }
    return accel.linkId
}

internal fun PhoneEngine.closeAllDirectAccelLocked(markUnreachable: Boolean = false): List<Pair<String, String>> {
    val closed = mutableListOf<Pair<String, String>>()
    for (macId in directAccel.keys.toList()) {
        val linkId = dropDirectAccelLocked(macId, markUnreachable = markUnreachable)
        if (linkId != null) closed += macId to linkId
    }
    return closed
}

internal fun PhoneEngine.dropDirectForMacLocked(macId: String) {
    directPeers.remove(macId)?.let { peer ->
        peer.dialJob?.cancel()
        peer.retryJob?.cancel()
        peer.readerJob?.cancel()
        peer.connection?.close()
    }
    dropDirectAccelLocked(macId)
    directAccelUnreachable.remove(macId)
    finishPageLocked(macId)
}

internal fun PhoneEngine.stopAllDirectLocked() {
    pairingDirectJob?.cancel()
    pairingDirectJob = null
    pairingDirectConnection?.close()
    pairingDirectConnection = null
    for (peer in directPeers.values) {
        peer.dialJob?.cancel()
        peer.retryJob?.cancel()
        peer.readerJob?.cancel()
        peer.connection?.close()
    }
    directPeers.clear()
    closeAllDirectAccelLocked()
    directAccelUnreachable.clear()
}

internal fun PhoneEngine.hasActiveDirectLink(macId: String): Boolean =
    directPeers[macId]?.connection != null || directAccel[macId]?.connection != null
