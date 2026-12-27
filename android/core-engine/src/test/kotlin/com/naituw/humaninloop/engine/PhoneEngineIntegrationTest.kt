package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.crypto.RawDeflate
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AgentsDelta
import com.naituw.humaninloop.protocol.AgentsSnapshot
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.AnswerAck
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AssetChunk
import com.naituw.humaninloop.protocol.AssetError
import com.naituw.humaninloop.protocol.AssetGet
import com.naituw.humaninloop.protocol.AssetLinkGet
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AwayAgentSet
import com.naituw.humaninloop.protocol.AwayGlobal
import com.naituw.humaninloop.protocol.AwayMuteAck
import com.naituw.humaninloop.protocol.AwaySessionSet
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.AwaySet
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.CanInterject
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmAck
import com.naituw.humaninloop.protocol.ConfirmChoiceView
import com.naituw.humaninloop.protocol.ConfirmDecide
import com.naituw.humaninloop.protocol.ConfirmDetailView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.ErrorBody
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.FollowSet
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.HelloAck
import com.naituw.humaninloop.protocol.HistoryExchangeGet
import com.naituw.humaninloop.protocol.HtmlChunk
import com.naituw.humaninloop.protocol.HtmlGet
import com.naituw.humaninloop.protocol.InboxSnapshot
import com.naituw.humaninloop.protocol.InterjectAck
import com.naituw.humaninloop.protocol.InterjectClear
import com.naituw.humaninloop.protocol.InterjectQuery
import com.naituw.humaninloop.protocol.InterjectSend
import com.naituw.humaninloop.protocol.InterjectState
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.MarksState
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.OptionView
import com.naituw.humaninloop.protocol.PairAccept
import com.naituw.humaninloop.protocol.PairCode
import com.naituw.humaninloop.protocol.PairDone
import com.naituw.humaninloop.protocol.PairPending
import com.naituw.humaninloop.protocol.PairRequest
import com.naituw.humaninloop.protocol.Ping
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Pong
import com.naituw.humaninloop.protocol.Presence
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestAck
import com.naituw.humaninloop.protocol.RequestFull
import com.naituw.humaninloop.protocol.RequestGet
import com.naituw.humaninloop.protocol.RequestNew
import com.naituw.humaninloop.protocol.RequestResolved
import com.naituw.humaninloop.protocol.RequestSeen
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.Resync
import com.naituw.humaninloop.protocol.SessionEdit
import com.naituw.humaninloop.protocol.SessionEditOp
import com.naituw.humaninloop.protocol.SessionEditResult
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.SessionHistoryGet
import com.naituw.humaninloop.protocol.SessionQuestion
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.SessionTitleLayer
import com.naituw.humaninloop.protocol.SessionTitleView
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.SlotState
import com.naituw.humaninloop.protocol.SlotTake
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskOptionsGet
import com.naituw.humaninloop.protocol.TaskSkillsGet
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.TaskStatus
import com.naituw.humaninloop.protocol.TaskTodosGet
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoChanged
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoDetailProject
import com.naituw.humaninloop.protocol.TodoGet
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoListGet
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoProjectsGet
import com.naituw.humaninloop.protocol.TodoWatch
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.protocol.TrafficSync
import com.naituw.humaninloop.protocol.Unpair
import com.naituw.humaninloop.protocol.Unpaired
import com.naituw.humaninloop.protocol.UploadAck
import com.naituw.humaninloop.protocol.UploadBegin
import com.naituw.humaninloop.protocol.UploadCancel
import com.naituw.humaninloop.protocol.UploadChunk
import com.naituw.humaninloop.protocol.WatchClose
import com.naituw.humaninloop.protocol.WatchFrame
import com.naituw.humaninloop.protocol.WatchOpen
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WireFormat
import com.naituw.humaninloop.protocol.WireMessage
import com.naituw.humaninloop.store.InMemorySecretStore
import com.naituw.humaninloop.store.LocalStore
import com.naituw.humaninloop.store.SecretReadResult
import com.naituw.humaninloop.store.SecretStore
import com.naituw.humaninloop.store.Vault
import com.naituw.humaninloop.transport.BrokerConnectParams
import com.naituw.humaninloop.transport.BrokerEndpoint
import com.naituw.humaninloop.transport.BrokerEvent
import com.naituw.humaninloop.transport.LoopbackBroker
import com.naituw.humaninloop.transport.TrafficObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Full end-to-end pure-JVM integration suite verifying [PhoneEngine] + [CoreStoreEngineStorage]
 * ([Vault] + [LocalStore] + [InMemorySecretStore]) + [LoopbackBroker] against a real encrypted
 * Mac gateway harness.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PhoneEngineIntegrationTest {

    private class FakeMacHarness(
        val broker: LoopbackBroker,
        val user: String,
        val password: String,
        val clock: TestEngineClock,
        val macId: String = Bytes.newId(),
        val macName: String = "Studio Mac",
        val epoch: String = "0123456789abcdef",
        val caps: Caps = Caps(
            trafficUsage = true,
            liveUpdate = true,
            newTask = true,
            taskSkills = true,
            interject = true,
            watch = true,
            todos = true,
            answerTodos = true,
            away = true,
            agentMute = true,
            annotations = true,
            attachmentAnnotations = true,
            htmlAnnotations = true,
            notes = true,
            sessionHistory = true,
            historyPictures = true,
            leanAgents = true,
            binary = true,
            assetPreview = true,
            htmlBlocks = true,
            attachmentLinks = true,
            attachmentImages = true,
            inlineAssets = true,
            messageRefs = true,
            sessionMarks = true,
        ),
    ) {
        val client = broker.makeClient()
        var macKeyPair = AhCrypto.KeyPair()
        var ticketId = Bytes.newId()
        var ticketSecret = Bytes.random(32)
        var ticketKey = AhCrypto.ticketKey(ticketSecret, ticketId)
        var pairTopic = Wire.topicPair(user, ticketId)
        val uplinkTopic = Wire.topicUp(user, macId)

        var phoneId: String? = null
        var pairKeys: AhCrypto.PairKeys? = null
        var phoneBinary = false
        var autoHello = true
        val receivedTypes = CopyOnWriteArrayList<String>()
        val receivedPlains = CopyOnWriteArrayList<Plain>()
        val wireViolations = CopyOnWriteArrayList<String>()
        val receivedUploads = HashMap<String, ByteArray>()
        val uploadAckCountByUpload = HashMap<String, Int>()
        private val uploadBuffers = HashMap<String, MutableMap<Long, ByteArray>>()
        private val uploadTotals = HashMap<String, Long>()
        var onMessage: (suspend (Plain, ByteArray?) -> Unit)? = null
        private var pumpJob: Job? = null

        suspend fun rotatePairingTicket(): PairCode {
            macKeyPair = AhCrypto.KeyPair()
            ticketId = Bytes.newId()
            ticketSecret = Bytes.random(32)
            ticketKey = AhCrypto.ticketKey(ticketSecret, ticketId)
            pairTopic = Wire.topicPair(user, ticketId)
            client.subscribe(listOf(pairTopic))
            return pairCode()
        }

        fun pairCode(): PairCode = PairCode(
            v = 1,
            h = "localhost",
            p = 8883,
            w = 8084,
            u = user,
            pw = password,
            r = Wire.DEFAULT_RELAY_URL,
            m = macId,
            mn = macName,
            t = ticketId,
            ts = Bytes.b64u(ticketSecret),
            ek = Bytes.b64u(macKeyPair.publicKey),
            x = (clock.nowMs() / 1000L) + 300L,
        )

        suspend fun start(scope: CoroutineScope) {
            client.connect(
                BrokerEndpoint(BrokerEndpoint.Kind.TLS, "localhost", 8883),
                BrokerConnectParams(clientId = "mac-$macId", username = user, password = password),
            )
            client.subscribe(listOf(pairTopic, uplinkTopic))
            publishOnline(true)
            pumpJob = scope.launch {
                client.events.collect { ev ->
                    if (ev is BrokerEvent.Message) handleMessage(ev.topic, ev.payload)
                }
            }
        }

        suspend fun publishOnline(online: Boolean) {
            val pres = Presence(o = if (online) 1 else 0, t = clock.nowMs() / 1000L, r = "mac", fg = 0, e = epoch)
            client.publish(
                Wire.topicPresence(user, macId),
                AhJson.encodeToString(Presence.serializer(), pres).toByteArray(),
                retain = true,
            )
        }

        suspend fun <M : WireMessage> sendToPhone(
            serializer: KSerializer<M>,
            body: M,
            compressed: Boolean = false,
            binary: Boolean = phoneBinary,
            timestamp: Long = clock.nowMs(),
        ) {
            val pid = phoneId ?: error("Not paired")
            val keys = pairKeys ?: error("No keys")
            val downTopic = Wire.topicDown(user, pid)
            val plain = Plain.of(serializer, body, nowMs = timestamp)
            val plainBytes = AhJson.encodeToString(Plain.serializer(), plain).toByteArray(Charsets.UTF_8)
            val payload = if (compressed) RawDeflate.compress(plainBytes) else plainBytes
            val frame = AhEnvelope.sealFrame(
                key = keys.m2p,
                scope = EnvelopeScope.Topic(downTopic),
                sender = macId,
                kid = Wire.KID_PAIR,
                plaintext = payload,
                compressed = compressed,
            )
            val wire = AhEnvelope.encode(frame, EnvelopeScope.Topic(downTopic), if (binary) WireFormat.BINARY else WireFormat.JSON)
            client.publish(downTopic, wire, retain = false)
        }

        suspend fun <M : WireMessage> sendBlobToPhone(serializer: KSerializer<M>, body: M, rawBytes: ByteArray) {
            val pid = phoneId ?: error("Not paired")
            val keys = pairKeys ?: error("No keys")
            val downTopic = Wire.topicDown(user, pid)
            val head = Plain.blobHeader(serializer, body, nowMs = clock.nowMs())
            val wire = AhEnvelope.sealBlob(keys.m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, head, rawBytes)!!
            client.publish(downTopic, wire, retain = false)
        }

        private suspend fun handleMessage(topic: String, payload: ByteArray) {
            if (topic == pairTopic) {
                val frame = AhEnvelope.parseFrame(payload)
                if (frame.sender == macId) return
                val opened = AhEnvelope.openMessage(ticketKey, EnvelopeScope.Topic(pairTopic), frame) as OpenedMessage.Message
                if (opened.plain.t == PairRequest.TYPE) {
                    val req = opened.plain.body(PairRequest.serializer(), PairRequest.TYPE)
                    phoneId = req.phoneId
                    val phonePub = Bytes.b64uDecode(req.ek)!!
                    val ss = macKeyPair.sharedSecret(phonePub)!!
                    pairKeys = AhCrypto.derivePairKeys(
                        ss,
                        AhCrypto.PairContext(macId, req.phoneId, ticketId, ticketSecret, macKeyPair.publicKey, phonePub),
                    )
                    // Send pair.pending on pairTopic (kid=0, ticketKey), then pair.accept on phone's downTopic (kid=1, pairKeys.m2p)
                    // matching `src-tauri/src/ios/gateway/pairing.rs:302` exactly!
                    val pendingWire = Plain.of(PairPending.serializer(), PairPending(macId), clock.nowMs())
                        .sealed(ticketKey, EnvelopeScope.Topic(pairTopic), macId, Wire.KID_TICKET, WireFormat.JSON)
                    client.publish(pairTopic, pendingWire)
                    val downTopic = Wire.topicDown(user, req.phoneId)
                    val acceptWire = Plain.of(PairAccept.serializer(), PairAccept(macId, macName, "mac-studio", caps), clock.nowMs())
                        .sealed(pairKeys!!.m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, WireFormat.JSON)
                    client.publish(downTopic, acceptWire)
                }
                return
            }
            if (topic == uplinkTopic) {
                val keys = pairKeys ?: return
                val frame = AhEnvelope.parseFrame(payload)
                val opened = AhEnvelope.openMessage(keys.p2m, EnvelopeScope.Topic(uplinkTopic), frame)
                val plain = when (opened) {
                    is OpenedMessage.Message -> opened.plain
                    is OpenedMessage.Blob -> opened.head
                }
                val blobBytes = (opened as? OpenedMessage.Blob)?.bytes
                receivedTypes.add(plain.t)
                receivedPlains.add(plain)
                validateIncomingWire(plain, blobBytes, frame.binary)

                when (plain.t) {
                    Hello.TYPE -> {
                        if (!autoHello) return
                        val hello = plain.body(Hello.serializer(), Hello.TYPE)
                        assertFalse("Hello must always arrive as JSON", frame.binary)
                        phoneBinary = hello.binary && caps.binary
                        sendToPhone(
                            HelloAck.serializer(),
                            HelloAck(hello.nonce, epoch, macName, "mac-studio", caps, SlotInfo(active = true, autoActivation = false)),
                            binary = false,
                        )
                        sendToPhone(InboxSnapshot.serializer(), InboxSnapshot(epoch = epoch, rev = 1L, items = emptyList()))
                        sendToPhone(
                            AgentsSnapshot.serializer(),
                            AgentsSnapshot(
                                epoch = epoch,
                                rev = 1L,
                                agents = listOf(
                                    AgentView(
                                        key = "claude:s1",
                                        kind = "claude",
                                        kindLabel = "Claude Code",
                                        sessionId = "s1",
                                        title = "Refactor",
                                        project = ProjectRef("p1", "AskHuman"),
                                        state = "working",
                                        startedAt = clock.nowMs() - 10_000L,
                                        lastActivityAt = clock.nowMs(),
                                        canInterject = CanInterject(true),
                                    ),
                                ),
                            ),
                            compressed = true,
                        )
                    }
                    UploadBegin.TYPE -> {
                        val begin = plain.body(UploadBegin.serializer(), UploadBegin.TYPE)
                        if (begin.uploadId in receivedUploads) {
                            sendToPhone(UploadAck.serializer(), UploadAck(begin.uploadId, begin.chunks, "complete"))
                            return
                        }
                        uploadBuffers[begin.uploadId] = LinkedHashMap()
                        uploadTotals[begin.uploadId] = begin.chunks
                        uploadAckCountByUpload[begin.uploadId] = 1
                        sendToPhone(UploadAck.serializer(), UploadAck(begin.uploadId, nextIndex = 0L, status = "ok"))
                    }
                    UploadChunk.TYPE -> {
                        // Enforce Rust gateway's strict blob-header contract (`gateway/mod.rs:1800`):
                        // blob upload.chunk header MUST NOT include a "data" key.
                        if (blobBytes != null) {
                            val bObj = plain.b as kotlinx.serialization.json.JsonObject
                            assertFalse("Blob upload.chunk header must omit 'data' key", "data" in bObj)
                        }
                        val chunk = plain.body(UploadChunk.serializer(), UploadChunk.TYPE)
                        val bytes = blobBytes ?: Bytes.b64uDecode(chunk.data)!!
                        val buf = uploadBuffers[chunk.uploadId]!!
                        buf[chunk.index] = bytes
                        val total = uploadTotals[chunk.uploadId]!!
                        val next = buf.size.toLong()
                        // Enforce Rust gateway's exact rolling ACK cadence (`gateway/assets.rs:733`):
                        // ACK only on the last chunk or every UPLOAD_ACK_EVERY_CHUNKS (4) chunks.
                        if (next >= total) {
                            val assembled = (0L until total).fold(ByteArray(0)) { acc, i -> acc + buf[i]!! }
                            receivedUploads[chunk.uploadId] = assembled
                            uploadAckCountByUpload[chunk.uploadId] = (uploadAckCountByUpload[chunk.uploadId] ?: 0) + 1
                            sendToPhone(UploadAck.serializer(), UploadAck(chunk.uploadId, nextIndex = total, status = "complete"))
                        } else if (next % Wire.UPLOAD_ACK_EVERY_CHUNKS.toLong() == 0L) {
                            uploadAckCountByUpload[chunk.uploadId] = (uploadAckCountByUpload[chunk.uploadId] ?: 0) + 1
                            sendToPhone(UploadAck.serializer(), UploadAck(chunk.uploadId, nextIndex = next, status = "ok"))
                        }
                    }
                }
                onMessage?.invoke(plain, blobBytes)
            }
        }

        /**
         * Strictly validates every outgoing phone->Mac message against Rust `src-tauri/src/ios/gateway/`
         * match arms so any verb/enum/field drift immediately records a violation.
         */
        private fun validateIncomingWire(plain: Plain, blobBytes: ByteArray?, frameBinary: Boolean) {
            fun record(msg: String) {
                wireViolations.add("${plain.t}: $msg")
            }
            when (plain.t) {
                Hello.TYPE -> {
                    val h = plain.body(Hello.serializer(), Hello.TYPE)
                    if (frameBinary) record("hello must always be JSON")
                    if (h.proto != Wire.PROTO) record("invalid proto=${h.proto}")
                    if (h.platform !in setOf("ios", "android")) record("invalid platform=${h.platform}")
                }
                Resync.TYPE -> {
                    val r = plain.body(Resync.serializer(), Resync.TYPE)
                    if (r.stream !in setOf("inbox", "agents")) record("unknown resync.stream=${r.stream}")
                }
                AnswerSubmit.TYPE -> {
                    val s = plain.body(AnswerSubmit.serializer(), AnswerSubmit.TYPE)
                    if (s.action !in AnswerSubmit.VALID_ACTIONS) record("unknown action=${s.action}")
                    s.directive?.let { d ->
                        if (d.kind !in AnswerDirective.VALID_KINDS) record("unknown directive=${d.kind}")
                        if (d.scope !in AnswerDirective.VALID_SCOPES) record("unknown directive scope=${d.scope}")
                    }
                }
                ConfirmDecide.TYPE -> {
                    val c = plain.body(ConfirmDecide.serializer(), ConfirmDecide.TYPE)
                    if (!c.dismiss && c.wireIndex == null) record("missing wireIndex when dismiss=false")
                }
                RequestGet.TYPE -> {
                    val r = plain.body(RequestGet.serializer(), RequestGet.TYPE)
                    if (r.requestId.isBlank()) record("blank requestId")
                }
                RequestAck.TYPE -> {
                    val r = plain.body(RequestAck.serializer(), RequestAck.TYPE)
                    if (r.requestId.isBlank()) record("blank requestId")
                }
                RequestSeen.TYPE -> {
                    val r = plain.body(RequestSeen.serializer(), RequestSeen.TYPE)
                    if (r.requestId.isBlank()) record("blank requestId")
                }
                FollowSet.TYPE -> {
                    val f = plain.body(FollowSet.serializer(), FollowSet.TYPE)
                    if (f.agentKey.isBlank()) record("blank agentKey")
                }
                WatchOpen.TYPE -> {
                    val w = plain.body(WatchOpen.serializer(), WatchOpen.TYPE)
                    if (w.agentKey.isBlank()) record("blank agentKey")
                }
                WatchClose.TYPE -> {
                    val w = plain.body(WatchClose.serializer(), WatchClose.TYPE)
                    if (w.agentKey.isBlank()) record("blank agentKey")
                }
                InterjectSend.TYPE -> {
                    val ij = plain.body(InterjectSend.serializer(), InterjectSend.TYPE)
                    if (ij.clientMsgId.isBlank() || ij.agentKey.isBlank()) record("blank clientMsgId/agentKey")
                    if (ij.text.trim().isEmpty() && ij.files.isEmpty()) record("empty interject")
                }
                InterjectClear.TYPE -> {
                    val ij = plain.body(InterjectClear.serializer(), InterjectClear.TYPE)
                    if (ij.clientMsgId.isBlank() || ij.agentKey.isBlank()) record("blank clientMsgId/agentKey")
                }
                InterjectQuery.TYPE -> {
                    val ij = plain.body(InterjectQuery.serializer(), InterjectQuery.TYPE)
                    if (ij.agentKey.isBlank()) record("blank agentKey")
                }
                TaskOptionsGet.TYPE -> {
                    plain.body(TaskOptionsGet.serializer(), TaskOptionsGet.TYPE)
                }
                TaskTodosGet.TYPE -> {
                    val t = plain.body(TaskTodosGet.serializer(), TaskTodosGet.TYPE)
                    if (t.workspaceId.isBlank()) record("blank workspaceId")
                }
                TaskSkillsGet.TYPE -> {
                    val t = plain.body(TaskSkillsGet.serializer(), TaskSkillsGet.TYPE)
                    if (t.workspaceId.isBlank() || t.agentKind.isBlank()) record("blank workspaceId/agentKind")
                }
                TaskCreate.TYPE -> {
                    val tc = plain.body(TaskCreate.serializer(), TaskCreate.TYPE)
                    if (tc.permission !in TaskCreate.VALID_PERMISSIONS) record("invalid permission=${tc.permission}")
                    if (tc.speed != null && tc.agentKind != "codex") record("speed only allowed for codex")
                    if (tc.allowMax == true && tc.agentKind != "cursor") record("allowMax only allowed for cursor")
                    if (tc.agentKind.isBlank() || tc.workspaceId.isBlank()) record("blank agentKind/workspaceId")
                    if (tc.text.trim().isEmpty() && tc.todoId == null && tc.skills.isEmpty()) record("empty task")
                }
                SlotTake.TYPE -> {
                    val s = plain.body(SlotTake.serializer(), SlotTake.TYPE)
                    if (s.clientMsgId.isBlank()) record("blank clientMsgId")
                }
                AwaySet.TYPE -> {
                    val a = plain.body(AwaySet.serializer(), AwaySet.TYPE)
                    if (a.clientMsgId.isBlank()) record("blank clientMsgId")
                    if (a.muteAll != null && (a.on || a.note != null)) record("mute changes Away mode")
                    if ((a.note?.length ?: 0) > AwayNote.MAX_CHARS) record("away note exceeds 500 chars")
                }
                AwayAgentSet.TYPE -> {
                    val a = plain.body(AwayAgentSet.serializer(), AwayAgentSet.TYPE)
                    if (a.clientMsgId.isBlank() || a.agent.isBlank()) record("blank clientMsgId/agent")
                }
                AwaySessionSet.TYPE -> {
                    val a = plain.body(AwaySessionSet.serializer(), AwaySessionSet.TYPE)
                    if (a.clientMsgId.isBlank()) record("blank clientMsgId")
                    if (a.sessionId.trim().isEmpty() || a.sessionId.length > 256) record("invalid sessionId")
                    if (a.setting !in setOf("follow", "away", "mute", "normal")) record("invalid setting=${a.setting}")
                    if ((a.note?.length ?: 0) > AwayNote.MAX_CHARS) record("session away note exceeds 500 chars")
                }
                SessionEdit.TYPE -> {
                    val e = plain.body(SessionEdit.serializer(), SessionEdit.TYPE)
                    if (e.clientMsgId.isBlank() || e.agentKey.isBlank()) record("blank clientMsgId/agentKey")
                    if (e.op != SessionEditOp.SET_MARK && e.op != SessionEditOp.SET_TITLE) record("invalid op=${e.op}")
                }
                TodoProjectsGet.TYPE -> {
                    plain.body(TodoProjectsGet.serializer(), TodoProjectsGet.TYPE)
                }
                TodoListGet.TYPE -> {
                    val g = plain.body(TodoListGet.serializer(), TodoListGet.TYPE)
                    if (g.id.isBlank()) record("blank id")
                }
                TodoOperation.TYPE -> {
                    val op = plain.body(TodoOperation.serializer(), TodoOperation.TYPE)
                    val hasId = !op.todoId.isNullOrEmpty()
                    val text = op.text?.trim().orEmpty()
                    when (op.op) {
                        TodoOperation.OP_ADD -> if (text.isEmpty() || '\u0000' in text) record("invalid add text")
                        TodoOperation.OP_EDIT -> if (!hasId || text.isEmpty() || '\u0000' in text) record("invalid edit")
                        TodoOperation.OP_COMPLETE,
                        TodoOperation.OP_RESTORE,
                        TodoOperation.OP_REMOVE,
                        TodoOperation.OP_RELEASE -> if (!hasId) record("missing todoId for ${op.op}")
                        TodoOperation.OP_NOTE -> if (!hasId || text.isEmpty() || '\u0000' in text) record("invalid note")
                        TodoOperation.OP_REMIND -> if (!hasId || op.on == null) record("invalid remind")
                        TodoOperation.OP_REORDER -> if (op.order == null) record("missing order for reorder")
                        else -> record("unsupported op=${op.op}")
                    }
                }
                TodoGet.TYPE -> {
                    val g = plain.body(TodoGet.serializer(), TodoGet.TYPE)
                    if (g.todoId.isBlank()) record("blank todoId")
                }
                TodoWatch.TYPE -> {
                    plain.body(TodoWatch.serializer(), TodoWatch.TYPE)
                }
                SessionHistoryGet.TYPE -> {
                    val h = plain.body(SessionHistoryGet.serializer(), SessionHistoryGet.TYPE)
                    if (h.reqId.isBlank() || h.agentKey.isBlank()) record("blank reqId/agentKey")
                    if (h.limit !in 1..Wire.SESSION_HISTORY_PAGE_MAX) record("invalid limit=${h.limit}")
                }
                HistoryExchangeGet.TYPE -> {
                    val h = plain.body(HistoryExchangeGet.serializer(), HistoryExchangeGet.TYPE)
                    if (h.reqId.isBlank() || h.id.isBlank()) record("blank reqId/id")
                }
                AssetGet.TYPE -> {
                    val a = plain.body(AssetGet.serializer(), AssetGet.TYPE)
                    if (!Bytes.isValidId(a.assetId)) record("invalid assetId=${a.assetId}")
                    if (a.variant != null && a.variant != "preview") record("invalid variant=${a.variant}")
                    if (a.count !in 1L..Wire.MAX_ASSET_CHUNKS_PER_GET.toLong()) record("invalid count=${a.count}")
                }
                HtmlGet.TYPE -> {
                    val h = plain.body(HtmlGet.serializer(), HtmlGet.TYPE)
                    if (!Bytes.isValidId(h.assetId)) record("invalid assetId=${h.assetId}")
                    if (h.ranges.size > 128) record("too many ranges=${h.ranges.size}")
                }
                AssetLinkGet.TYPE -> {
                    val a = plain.body(AssetLinkGet.serializer(), AssetLinkGet.TYPE)
                    if (a.reqId.isBlank() || !Bytes.isValidId(a.assetId) || a.refKey.isBlank()) record("invalid link.get")
                }
                UploadBegin.TYPE -> {
                    val u = plain.body(UploadBegin.serializer(), UploadBegin.TYPE)
                    if (!Bytes.isValidId(u.uploadId)) record("invalid uploadId=${u.uploadId}")
                    if (u.chunks <= 0L || u.sha256.length != 64) record("invalid chunks/sha256")
                    val scopeCount = listOfNotNull(u.scope.requestId, u.scope.agentKey, u.scope.taskId).size
                    if (scopeCount != 1) record("upload scope must have exactly 1 target, got $scopeCount")
                }
                UploadChunk.TYPE -> {
                    if (blobBytes != null) {
                        val bObj = plain.b as kotlinx.serialization.json.JsonObject
                        if ("data" in bObj) record("blob upload.chunk header must omit 'data'")
                    }
                    val c = plain.body(UploadChunk.serializer(), UploadChunk.TYPE)
                    if (!Bytes.isValidId(c.uploadId)) record("invalid uploadId=${c.uploadId}")
                }
                UploadCancel.TYPE -> {
                    val c = plain.body(UploadCancel.serializer(), UploadCancel.TYPE)
                    if (!Bytes.isValidId(c.uploadId)) record("invalid uploadId=${c.uploadId}")
                }
                TrafficSync.TYPE -> {
                    val t = plain.body(TrafficSync.serializer(), TrafficSync.TYPE)
                    if (t.records.any { it.deviceKind != "phone" }) record("non-phone deviceKind in traffic.usage")
                }
                PairDone.TYPE, Ping.TYPE, Pong.TYPE, Unpair.TYPE -> Unit
                else -> record("unknown client->Mac message type")
            }
        }

        fun close() {
            pumpJob?.cancel()
            client.close()
            assertTrue("Wire contract violations: $wireViolations", wireViolations.isEmpty())
        }
    }

    private suspend fun awaitUntil(timeoutMs: Long = 5_000L, predicate: suspend () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) delay(15L)
        }
    }

    @Test
    fun incompletePairingReadNeverPrunesPersistedReplies() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val root = Files.createTempDirectory("outbox-recovery").toFile()
        val local = LocalStore(root)
        val backing = InMemorySecretStore()
        val secrets = object : SecretStore by backing {
            var failListing = true
            var failReading = true
            override fun keys(prefix: String): List<String> {
                if (failListing) throw java.io.IOException("Vault locked")
                return backing.keys(prefix)
            }

            override fun getResult(key: String): SecretReadResult =
                if (failReading && key.startsWith("pairing.")) SecretReadResult.Failed("Key unavailable")
                else backing.getResult(key)
        }
        val storage = CoreStoreEngineStorage(Vault(secrets), local, clock)
        val macId = Bytes.newId()
        val caps = Caps(newTask = false, interject = false, watch = false)
        storage.savePairing(StoredPairing(macId, "Mac", m2pKey = Bytes.random(32), p2mKey = Bytes.random(32), caps = caps, pairedAtMs = 1L))
        storage.saveOutboxItem(StoredOutboxItem("queued", macId, "request", StoredOutboxItem.Kind.ANSWER, "{}", createdAtMs = 1L))
        val engine = PhoneEngine(storage, broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        try {
            for (listing in listOf(true, false)) {
                secrets.failListing = listing
                engine.start()
                assertEquals("queued", LocalStore(root).outboxItems().single().clientMsgId)
                assertFalse(engine.state.value.pairingsLoaded)
                assertTrue(engine.state.value.pairingStorageIssue)
            }
            secrets.failReading = false
            engine.refresh()
            assertTrue(engine.state.value.pairingsLoaded)
            assertFalse(engine.state.value.pairingStorageIssue)
            assertEquals(macId, engine.state.value.macs.single().id)
            assertEquals(SubmissionVerdict.Pending, engine.submissionVerdict(macId, "request", "queued"))
        } finally {
            engine.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun remoteUnpairSurvivesHistoryWriteFailureWithoutStoppingOtherMacs() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val first = FakeMacHarness(broker, "acct1", "pw1", clock)
        val second = FakeMacHarness(broker, "acct1", "pw1", clock)
        val root = Files.createTempDirectory("remote-unpair").toFile()
        val vault = Vault(InMemorySecretStore())
        val engine = PhoneEngine(vault, LocalStore(root), broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        val events = mutableListOf<EngineEvent>()
        backgroundScope.launch { engine.events.collect { events.add(it) } }
        try {
            engine.start()
            engine.setUiForeground(true)
            for (mac in listOf(first, second)) {
                mac.start(backgroundScope)
                engine.startPairing(mac.pairCode().encode())
                runCurrent()
                engine.finishPairing()
            }
            assertEquals(2, vault.pairings().size)
            assertTrue(File(root, "history.json").mkdir())
            first.sendToPhone(Unpaired.serializer(), Unpaired)
            second.sendToPhone(SlotState.serializer(), SlotState(2L, false, false))
            runCurrent()
            assertEquals(second.macId, vault.pairings().single().macId)
            assertEquals(false, engine.state.value.macs.single().slot?.active)
            val removed = events.filterIsInstance<EngineEvent.MacUnpaired>().single()
            assertEquals(first.macId, removed.macId)
            assertTrue(removed.cleanupFailed)
            assertTrue(runCatching { engine.unpair(second.macId) }.exceptionOrNull() is IllegalStateException)
            assertEquals(second.macId, vault.pairings().single().macId)
        } finally {
            engine.close()
            first.close()
            second.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun muteCommandsMatchRepliesAndOnlySnapshotsChangeMuteState() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val engine = PhoneEngine(InMemoryEngineStorage(), broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            val host = async { engine.setHostMute(mac.macId, true) }
            val agent = async { engine.setAgentMute(mac.macId, "codex", true) }
            runCurrent()
            val h = mac.receivedPlains.single { it.t == AwaySet.TYPE }.body(AwaySet.serializer(), AwaySet.TYPE)
            val a = mac.receivedPlains.single { it.t == AwayAgentSet.TYPE }.body(AwayAgentSet.serializer(), AwayAgentSet.TYPE)
            assertEquals(AwaySet(h.clientMsgId, on = false, muteAll = true), h)
            assertEquals(AwayAgentSet(a.clientMsgId, "codex", true), a)
            val wrongMacAck = Plain.of(AwayMuteAck.serializer(), AwayMuteAck(h.clientMsgId, false, "restoring"), clock.nowMs())
            engine.dispatchMacMessage("other-mac", wrongMacAck, null)
            mac.sendToPhone(AwayMuteAck.serializer(), AwayMuteAck(a.clientMsgId, true))
            runCurrent()
            assertEquals(AwayMuteResult.Ok, agent.await())
            assertFalse(host.isCompleted)
            assertFalse(engine.state.value.macs.single().hasAnyMute)
            mac.sendToPhone(AwayMuteAck.serializer(), AwayMuteAck(h.clientMsgId, true))
            assertEquals(AwayMuteResult.Ok, host.await())
            val stale = Plain.of(AwaySet.serializer(), h, clock.nowMs())
            assertFalse(engine.sendPlain(stale, mac.macId, muteKey = "${mac.macId}|${h.clientMsgId}"))

            val muted = AwayState(
                rev = 5, global = AwayGlobal(123), muteAll = true,
                mutedAgents = listOf("codex"), configuredAgents = listOf("codex", "claude"),
            )
            mac.sendToPhone(AwayState.serializer(), muted)
            mac.sendToPhone(AwayState.serializer(), muted.copy(rev = 4, muteAll = false))
            runCurrent()
            val snapshot = engine.state.value
            assertTrue(snapshot.macs.single().isHostMuted)
            assertEquals(listOf("codex"), snapshot.macs.single().mutedAgents)
            assertEquals(listOf("codex", "claude"), snapshot.macs.single().configuredAgents)
            assertFalse(snapshot.awayOverview.isGlobal)
            assertTrue(snapshot.awayOverview.macs.single().isHostMuted)
            assertTrue(snapshot.awayOverview.startable.isEmpty())
            assertFalse(AwayOverview.isAway("s1", snapshot.macs.single()))
            assertTrue(engine.endAllAwayResults().isEmpty())

            mac.onMessage = { plain, _ ->
                if (plain.t == AwaySet.TYPE) {
                    val resume = plain.body(AwaySet.serializer(), AwaySet.TYPE)
                    assertEquals(AwaySet(resume.clientMsgId, on = false, muteAll = false, allAgents = true), resume)
                    mac.sendToPhone(AwayMuteAck.serializer(), AwayMuteAck(resume.clientMsgId, true))
                }
            }
            assertEquals(AwayMuteResult.Ok, engine.setHostMute(mac.macId, false, allAgents = true))
            assertTrue(engine.state.value.macs.single().isHostMuted)
            mac.sendToPhone(AwayState.serializer(), muted.copy(rev = 6, global = null, muteAll = false, mutedAgents = null))
            runCurrent()
            assertFalse(engine.state.value.awayOverview.isGlobal)
            assertFalse(engine.state.value.macs.single().hasAnyMute)
            assertEquals(mac.macId, engine.state.value.awayOverview.startable.single().id)
        } finally {
            engine.close()
            mac.close()
        }
    }

    @Test
    fun muteRejectionsPreserveBlockersAndPendingCallsEndOnTimeoutOrDisconnect() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val engine = PhoneEngine(
            InMemoryEngineStorage(), broker.makeClient(), backgroundScope, clock,
            EngineConfig("Phone", appVersion = "1", replyTimeoutMs = 1_000L),
        )
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            mac.onMessage = { plain, _ ->
                when (plain.t) {
                    AwaySet.TYPE -> {
                        val set = plain.body(AwaySet.serializer(), AwaySet.TYPE)
                        mac.sendToPhone(
                            AwayMuteAck.serializer(),
                            AwayMuteAck(set.clientMsgId, false, "blockedByPending", 2, listOf("claude"), "req-1"),
                        )
                    }
                    AwayAgentSet.TYPE -> {
                        val set = plain.body(AwayAgentSet.serializer(), AwayAgentSet.TYPE)
                        val reason = if (set.agent == "codex") "restoring" else "invalidAgent"
                        mac.sendToPhone(AwayMuteAck.serializer(), AwayMuteAck(set.clientMsgId, false, reason))
                    }
                }
            }
            assertEquals(AwayMuteResult.BlockedByPending(2, listOf("claude"), "req-1"), engine.setHostMute(mac.macId, true))
            assertEquals(AwayMuteResult.Restoring, engine.setAgentMute(mac.macId, "codex", true))
            assertEquals(AwayMuteResult.InvalidAgent, engine.setAgentMute(mac.macId, "unknown", true))
            mac.onMessage = null
            val timeout = runCatching { engine.setHostMute(mac.macId, false) }.exceptionOrNull()
            assertTrue(timeout is BackendException.TimedOut)
            assertTrue(engine.muteBoxes.isEmpty())
            val resume = mac.receivedPlains.last { it.t == AwaySet.TYPE }.body(AwaySet.serializer(), AwaySet.TYPE)
            assertEquals(AwaySet(resume.clientMsgId, on = false, muteAll = false, allAgents = false), resume)
            val pending = async { runCatching { engine.setAgentMute(mac.macId, "codex", false) }.exceptionOrNull() }
            runCurrent()
            mac.sendToPhone(AwayMuteAck.serializer(), AwayMuteAck(resume.clientMsgId, true))
            runCurrent()
            assertFalse(pending.isCompleted)
            mac.publishOnline(false)
            runCurrent()
            assertTrue(pending.isCompleted)
            assertTrue(pending.await() is BackendException.MacOffline)
            assertTrue(engine.muteBoxes.isEmpty())
        } finally {
            engine.close()
            mac.close()
        }
    }

    @Test
    fun legacyAwaySupportDoesNotAllowMuteCommands() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val caps = Caps(newTask = false, interject = false, watch = false, away = true)
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock, caps = caps)
        mac.start(backgroundScope)
        val engine = PhoneEngine(InMemoryEngineStorage(), broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            assertTrue(runCatching { engine.setHostMute(mac.macId, true) }.exceptionOrNull() is BackendException.Rejected)
            assertTrue(runCatching { engine.setAgentMute(mac.macId, "codex", true) }.exceptionOrNull() is BackendException.Rejected)
            assertFalse(mac.receivedTypes.any { it == AwaySet.TYPE || it == AwayAgentSet.TYPE })
        } finally {
            engine.close()
            mac.close()
        }
    }

    @Test
    fun concurrentTodoRefreshWaitsForItsOwnPostChangeReply() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val engine = PhoneEngine(InMemoryEngineStorage(), broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            val project = "project"
            val initial = async { engine.todoList(mac.macId, project) }
            runCurrent()
            mac.sendToPhone(TodoChanged.serializer(), TodoChanged(2L))
            runCurrent()
            val refresh = async { engine.todoList(mac.macId, project) }
            runCurrent()
            val old = ProjectTodos(id = project, name = "SampleApp", rev = 1)
            mac.sendToPhone(ProjectTodos.serializer(), old)
            runCurrent()
            assertEquals(1L, initial.await().rev)
            assertFalse(refresh.isCompleted)
            assertEquals(2, mac.receivedTypes.count { it == TodoListGet.TYPE })
            mac.sendToPhone(ProjectTodos.serializer(), old.copy(rev = 2))
            runCurrent()
            assertEquals(2L, refresh.await().rev)

            val abandoned = async { engine.todoList(mac.macId, project) }
            runCurrent()
            abandoned.cancel()
            val replacement = async { engine.todoList(mac.macId, project) }
            runCurrent()
            assertEquals(3, mac.receivedTypes.count { it == TodoListGet.TYPE })
            mac.sendToPhone(ProjectTodos.serializer(), old.copy(rev = 3))
            runCurrent()
            assertFalse(replacement.isCompleted)
            assertEquals(4, mac.receivedTypes.count { it == TodoListGet.TYPE })
            mac.sendToPhone(ProjectTodos.serializer(), old.copy(rev = 4))
            runCurrent()
            assertEquals(4L, replacement.await().rev)
        } finally {
            engine.close()
            mac.close()
        }
    }

    @Test
    fun candidateSurvivesRestartAndNeedsFreshAuthenticatedHelloAndSnapshot() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.autoHello = false
        mac.start(backgroundScope)
        val secrets = InMemorySecretStore()
        val root = Files.createTempDirectory("candidate").toFile()
        fun phone() = PhoneEngine(
            Vault(secrets), LocalStore(root), broker.makeClient(), backgroundScope, clock,
            EngineConfig("Phone", appVersion = "1", replyTimeoutMs = 1_000L),
        )
        fun nonce() = mac.receivedPlains.last { it.t == Hello.TYPE }.body(Hello.serializer(), Hello.TYPE).nonce
        fun ack(nonce: String) = HelloAck(nonce, mac.epoch, mac.macName, caps = mac.caps, slot = SlotInfo(false, false))
        suspend fun snapshot() = mac.sendToPhone(InboxSnapshot.serializer(), InboxSnapshot(mac.epoch, 1L, emptyList()))
        val first = phone()
        first.start()
        first.setUiForeground(true)
        first.startPairing(mac.pairCode().encode())
        runCurrent()
        val old = nonce()
        assertTrue(mac.receivedTypes.indexOf(PairDone.TYPE) in 0 until mac.receivedTypes.indexOf(Hello.TYPE))
        assertEquals(PairingStage.Finishing, first.state.value.pairing?.stage)
        assertTrue(first.state.value.macs.isEmpty())
        val vault = Vault(secrets)
        assertNotNull(vault.candidate)
        assertTrue(vault.pairings().isEmpty())
        assertEquals(null, vault.broker)
        first.close()
        mac.receivedTypes.clear()
        mac.receivedPlains.clear()

        val engine = phone()
        val events = mutableListOf<EngineEvent>()
        backgroundScope.launch { engine.events.collect { events.add(it) } }
        try {
            engine.start()
            engine.setUiForeground(true)
            runCurrent()
            val fresh = nonce()
            assertTrue(old != fresh)
            assertTrue(mac.receivedTypes.indexOf(PairDone.TYPE) in 0 until mac.receivedTypes.indexOf(Hello.TYPE))
            val done = mac.receivedPlains.single { it.t == PairDone.TYPE }
            assertEquals("Phone", done.body(PairDone.serializer(), PairDone.TYPE).name)
            mac.sendToPhone(HelloAck.serializer(), ack(old))
            val stale = clock.nowMs() - Wire.CLOCK_SKEW_MS - 1L
            mac.sendToPhone(ErrorBody.serializer(), ErrorBody(old, "clock_skew"), timestamp = stale)
            runCurrent()
            assertFalse(engine.state.value.clockSkew)
            mac.sendToPhone(ErrorBody.serializer(), ErrorBody(fresh, "clock_skew"), timestamp = stale)
            runCurrent()
            assertTrue(engine.state.value.clockSkew)
            assertTrue(vault.pairings().isEmpty())
            mac.sendToPhone(HelloAck.serializer(), ack(fresh))
            mac.sendToPhone(HelloAck.serializer(), ack(fresh))
            runCurrent()
            assertFalse(engine.state.value.clockSkew)
            assertEquals(PairingStage.Done(mac.macId), engine.state.value.pairing?.stage)
            assertEquals(1, events.filterIsInstance<EngineEvent.PairingFinished>().size)
            assertEquals(null, vault.candidate)
            assertEquals(mac.macId, vault.pairings().single().macId)
            assertEquals(mac.user, vault.broker?.username)
            assertEquals(MacLink.CONNECTING, engine.state.value.macs.single().link)
            advanceTimeBy(1_001L)
            assertTrue(Resync.TYPE in mac.receivedTypes)
            snapshot()
            runCurrent()
            assertEquals(MacLink.ONLINE, engine.state.value.macs.single().link)

            engine.connection.reconnectNow()
            runCurrent()
            val next = nonce()
            assertTrue(next != fresh)
            snapshot()
            mac.sendToPhone(HelloAck.serializer(), ack(next), timestamp = stale)
            runCurrent()
            assertTrue(engine.state.value.clockSkew)
            assertEquals(MacLink.CONNECTING, engine.state.value.macs.single().link)
            mac.sendToPhone(HelloAck.serializer(), ack(next))
            runCurrent()
            assertEquals(MacLink.CONNECTING, engine.state.value.macs.single().link)
            snapshot()
            runCurrent()
            assertEquals(MacLink.ONLINE, engine.state.value.macs.single().link)
            assertEquals(1, events.filterIsInstance<EngineEvent.PairingFinished>().size)
        } finally {
            engine.close()
            mac.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun unconfirmedCandidateExpiresWithoutCreatingPairing() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.autoHello = false
        mac.start(backgroundScope)
        val storage = InMemoryEngineStorage()
        val engine = PhoneEngine(storage, broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        engine.start()
        engine.startPairing(mac.pairCode().encode())
        runCurrent()
        assertNotNull(storage.loadCandidate())
        advanceTimeBy(Wire.PAIR_DONE_TIMEOUT_SECS * 1_000L + 1L)
        assertEquals(PairingStage.Failed(PairingFailure.Timeout), engine.state.value.pairing?.stage)
        assertEquals(null, storage.loadCandidate())
        assertTrue(storage.loadPairings().isEmpty())
        engine.close()
        mac.close()
    }

    @Test
    fun encryptedRecallRejectsUnrelatedRepliesAndWatchRestartsAtOne() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val engine = PhoneEngine(InMemoryEngineStorage(), broker.makeClient(), backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        engine.start()
        engine.setUiForeground(true)
        engine.setServiceActive(true)
        engine.startPairing(mac.pairCode().encode())
        runCurrent()
        val agent = "claude:s1"
        fun latestQuery() = mac.receivedPlains.last { it.t == InterjectQuery.TYPE }
            .body(InterjectQuery.serializer(), InterjectQuery.TYPE)
        val dropped = async { runCatching { engine.recallInterject(mac.macId, agent) } }
        runCurrent()
        val original = latestQuery()
        advanceTimeBy(engine.config.replyTimeoutMs + 1L)
        assertTrue(dropped.await().exceptionOrNull() is BackendException.TimedOut)
        val recalled = async { engine.recallInterject(mac.macId, agent) }
        runCurrent()
        val query = latestQuery()
        assertEquals(original.clientMsgId, query.clientMsgId)
        assertTrue(query.editable && query.take && query.clientMsgId != null)
        val reply = InterjectState(agent, 1, "editable", query.clientMsgId, editable = 0, revision = 3, recalled = 1)
        mac.sendToPhone(InterjectState.serializer(), reply.copy(clientMsgId = "different"))
        mac.sendToPhone(InterjectState.serializer(), reply.copy(agentKey = "other"))
        runCurrent()
        assertFalse(recalled.isCompleted)
        mac.sendToPhone(InterjectState.serializer(), reply)
        runCurrent()
        assertEquals(InterjectInfo(1, "editable", 0, 3, 1), recalled.await())
        assertFalse(InterjectClear.TYPE in mac.receivedTypes)
        val next = async { engine.recallInterject(mac.macId, agent) }
        runCurrent()
        val nextId = latestQuery().clientMsgId
        assertTrue(nextId != query.clientMsgId)
        mac.sendToPhone(InterjectState.serializer(), reply.copy(clientMsgId = nextId, text = null, recalled = 0))
        runCurrent()
        assertEquals(0L, next.await().recalled)

        engine.watch(mac.macId, agent, true)
        val frame = WatchFrame(agent, 8L, buildJsonObject {
            put("phase", "working")
            putJsonObject("latestText") {
                put("kind", "thinking")
                put("revision", "v")
                put("text", "Old")
            }
        })
        mac.sendToPhone(WatchFrame.serializer(), frame)
        runCurrent()
        assertNotNull(engine.state.value.watches.values.single().latestHeld)
        engine.setUiForeground(false)
        engine.setUiForeground(true)
        mac.sendToPhone(WatchFrame.serializer(), WatchFrame(agent, 1L, buildJsonObject {
            put("phase", "working")
            putJsonObject("latestText") {
                put("same", true)
                put("kind", "thinking")
                put("revision", "v")
            }
        }))
        runCurrent()
        val watch = engine.state.value.watches.values.single()
        assertEquals(1L, watch.seq)
        assertEquals(null, watch.latestHeld)
        assertEquals(null, watch.frame?.latestText)
        engine.close()
        mac.close()
    }

    @Test
    fun failedPublishAndOmittedSnapshotKeepTheSubmissionUntilItsOwnReceipt() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val root = Files.createTempDirectory("verdict").toFile()
        val vault = Vault(InMemorySecretStore())
        val local = LocalStore(root)
        val storage = CoreStoreEngineStorage(vault, local, clock)
        val client = broker.makeClient()
        val engine = PhoneEngine(storage, client, backgroundScope, clock, EngineConfig("Phone", appVersion = "1"))
        val app = AppStore(engine, backgroundScope, clock)
        val events = mutableListOf<EngineEvent>()
        backgroundScope.launch { engine.events.collect { events.add(it) } }
        try {
            storage.saveOutboxItem(StoredOutboxItem("orphan", "unpaired", "old", StoredOutboxItem.Kind.ANSWER, "{}", createdAtMs = 1L))
            val orphan = local.outboxItems().single()
            local.saveOutbox(orphan.copy(clientMsgId = "other", kind = com.naituw.humaninloop.store.OutboxKind.TASK))
            engine.start()
            assertTrue(local.outboxItems().isEmpty())
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            val request = RequestView(
                id = "request", kind = "ask", agent = AgentRef("agent", "Agent"), project = ProjectRef("p", "SampleApp"),
                source = "mcp", createdAt = clock.nowMs(), contentHash = "hash",
                ask = AskView(true, MessageView("Question", emptyList()), emptyList(), false, true),
            )
            mac.sendToPhone(RequestNew.serializer(), RequestNew(2L, request, true))
            runCurrent()
            val member = InboxItem.key(mac.macId, request.id)
            app.setFilter(InboxFilter(type = InboxTypeFilter.CONFIRMATIONS))
            assertEquals(0, app.snapshot.value.orderedRows.size)
            assertEquals(1, app.snapshot.value.totalPendingPageCount)
            assertEquals(request, app.snapshot.value.rowForMember(member)?.displayed?.view)
            app.setViewingRequest(member)
            val answer = AnswerItem(0, listOf(1), "chosen", images = listOf("image"), files = listOf("file"))
            client.failsPublishes = true
            val failed = runCatching { engine.submitAnswer(mac.macId, request.id, "send", listOf(answer)) }
            assertTrue(failed.exceptionOrNull() is BackendException.MacOffline)
            val id = local.outboxItems().single().clientMsgId
            val key = SubmissionKey(mac.macId, request.id, id)
            assertEquals(SubmissionVerdict.Retryable("connection"), engine.state.value.submissions[key])
            assertTrue(runCatching { engine.retrySubmission(id) }.isFailure)
            client.failsPublishes = false
            engine.retrySubmission(id)
            app.recordSentReceipt(mac.macId, request.id, "Question")
            mac.sendToPhone(AnswerAck.serializer(), AnswerAck(id, "wrong", "accepted"))
            mac.sendToPhone(ConfirmAck.serializer(), ConfirmAck(id, request.id, "accepted"))
            mac.sendToPhone(InboxSnapshot.serializer(), InboxSnapshot(mac.epoch, 3L, emptyList()))
            runCurrent()
            assertEquals(SubmissionVerdict.Pending, app.snapshot.value.activeSubmissions[key])
            assertEquals(null, app.snapshot.value.sentReceipt)
            assertEquals(id, local.outboxItems().single().clientMsgId)
            assertEquals(1, engine.state.value.inbox.size)
            mac.sendToPhone(AnswerAck.serializer(), AnswerAck(id, request.id, "invalid", "needsWake"))
            runCurrent()
            val rejected = SubmissionVerdict.Rejected("needsWake", "needsWake")
            assertEquals(rejected, engine.state.value.submissions[key])
            assertTrue(local.outboxItems().isEmpty())
            assertEquals(RequestState.Pending, engine.requestState(member))
            assertEquals(rejected, engine.state.value.inbox.single().rejection)
            assertEquals(null, app.snapshot.value.sentReceipt)
            val next = engine.submitAnswer(mac.macId, request.id, "send", listOf(answer), wake = true)
            mac.sendToPhone(RequestResolved.serializer(), RequestResolved(4L, request.id, "answered"))
            runCurrent()
            assertEquals(next, local.outboxItems().single().clientMsgId)
            mac.sendToPhone(AnswerAck.serializer(), AnswerAck(next, request.id, "accepted"))
            runCurrent()
            assertEquals(SubmissionVerdict.Accepted, engine.submissionVerdict(mac.macId, request.id, next))
            assertEquals(next, events.filterIsInstance<EngineEvent.RequestFinished>().single().acceptedClientMsgId)
            assertEquals(request.id, app.snapshot.value.sentReceipt?.requestId)
            assertEquals(null, app.snapshot.value.endedBanner)
            assertEquals(listOf(answer), LocalStore(root).history().single().answers)
            assertTrue(local.outboxItems().isEmpty())
            val revision = engine.state.value.historyRevision
            engine.unpair(mac.macId)
            runCurrent()
            assertTrue(engine.state.value.historyRevision > revision)
            assertEquals(1, events.filterIsInstance<EngineEvent.MacUnpaired>().size)
            assertTrue(LocalStore(root).history().isEmpty())
            assertTrue(app.snapshot.value.history.isEmpty())
        } finally {
            engine.close()
            mac.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun requestGetReleasesItsReservationOnReferencedErrorAndTimeout() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val engine = PhoneEngine(
            InMemoryEngineStorage(), broker.makeClient(), backgroundScope, clock,
            EngineConfig("Phone", appVersion = "1", replyTimeoutMs = 500L),
        )
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            val summary = RequestSummary(
                id = "missing", kind = "ask", project = ProjectRef("p", "SampleApp"), agent = AgentRef("agent", "Agent"),
                createdAt = clock.nowMs(), preview = "Question", contentHash = "hash", size = 42L,
            )
            mac.sendToPhone(InboxSnapshot.serializer(), InboxSnapshot(mac.epoch, 2L, listOf(summary)))
            runCurrent()
            val first = mac.receivedPlains.single { it.t == RequestGet.TYPE }
            mac.sendToPhone(ErrorBody.serializer(), ErrorBody(first.i, "not_found"))
            runCurrent()
            assertTrue(Resync.TYPE in mac.receivedTypes)
            engine.prioritizeRequest(mac.macId, summary.id)
            runCurrent()
            assertEquals(2, mac.receivedTypes.count { it == RequestGet.TYPE })
            advanceTimeBy(501L)
            engine.prioritizeRequest(mac.macId, summary.id)
            runCurrent()
            assertEquals(3, mac.receivedTypes.count { it == RequestGet.TYPE })
        } finally {
            engine.close()
            mac.close()
        }
    }

    @Test
    fun taskTimeoutDisconnectAndRetryKeepIdentityAndDistinguishLaunchFromMatch() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val client = broker.makeClient()
        val engine = PhoneEngine(
            InMemoryEngineStorage(), client, backgroundScope, clock,
            EngineConfig("Phone", appVersion = "1", replyTimeoutMs = 500L),
        )
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            val id = mac.macId
            engine.loadTaskOptions(id, forceReload = true)
            engine.loadTaskSkills(id, "workspace", "codex")
            advanceTimeBy(501L)
            assertEquals(TaskOptionsState.Failed("timeout"), engine.state.value.taskOptions[id])
            assertEquals(TaskSkillsState.Failed("timeout"), engine.state.value.taskSkills.values.single())
            client.failsPublishes = true
            val draft = TaskDraft("workspace", "SampleApp", "codex", "Codex", permission = TaskCreate.PERMISSION_DEFAULT, text = "Run")
            val taskId = engine.createTask(id, draft)
            assertTrue(engine.state.value.tasks.single().canRetry)
            client.failsPublishes = false
            engine.retryTask(taskId)
            runCurrent()
            val create = mac.receivedPlains.single { it.t == TaskCreate.TYPE }
            assertEquals(taskId, create.body(TaskCreate.serializer(), TaskCreate.TYPE).clientMsgId)
            mac.sendToPhone(TaskStatus.serializer(), TaskStatus(taskId, "launched"))
            runCurrent()
            val launched = engine.state.value.tasks.single()
            assertTrue(launched.launched && !launched.unmatched)
            advanceTimeBy(60_001L)
            assertEquals(launched, engine.state.value.tasks.single())
            advanceTimeBy(5_000L)
            assertTrue(engine.state.value.tasks.single().canRetry)
            engine.retryTask(taskId)
            runCurrent()
            mac.sendToPhone(TaskStatus.serializer(), TaskStatus(taskId, "launched"))
            runCurrent()
            val history = async { runCatching { engine.sessionHistory(id, "codex:session", 0L, null, 10) } }
            runCurrent()
            assertFalse(history.isCompleted)
            mac.publishOnline(false)
            runCurrent()
            assertTrue(history.isCompleted)
            assertTrue(history.await().exceptionOrNull() is BackendException.MacOffline)
            val lost = engine.state.value.tasks.single()
            assertTrue(lost.canRetry && !lost.unmatched)
        } finally {
            engine.close()
            mac.close()
        }
    }

    @Test
    fun cacheFailureIsLocalAndTrafficPersistenceReportsRecovery() = runTest {
        val clock = TestEngineClock()
        val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
        val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
        mac.start(backgroundScope)
        val root = Files.createTempDirectory("traffic").toFile()
        val local = LocalStore(root)
        lateinit var engine: PhoneEngine
        val observer = object : TrafficObserver {
            override fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean) =
                engine.trafficObserver.onBytesSent(topic, payloadBytes, wireBytes, confirmed)
            override fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean) =
                engine.trafficObserver.onBytesReceived(topic, payloadBytes, wireBytes, retained)
        }
        engine = PhoneEngine(
            Vault(InMemorySecretStore()), local, broker.makeClient(observer), backgroundScope, clock,
            EngineConfig("Phone", appVersion = "1"),
        )
        try {
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            runCurrent()
            val asset = AssetRef(Bytes.newId(), "file", 3, "text/plain", false)
            local.assets.directory.writeText("not a directory")
            val download = async { runCatching { engine.download(mac.macId, asset) } }
            runCurrent()
            val bytes = "abc".encodeToByteArray()
            val before = local.trafficLedger().daily.single()
            mac.sendBlobToPhone(AssetChunk.serializer(), AssetChunk(asset.assetId, 0L, 1L, 3L), bytes)
            runCurrent()
            assertTrue(download.await().exceptionOrNull() is BackendException.Unavailable)
            val after = local.trafficLedger().daily.single()
            val payload = after.payloadBytesIn - before.payloadBytesIn
            assertTrue(payload > 0 && after.wireBytesIn - before.wireBytesIn > payload)
            assertEquals(payload, after.assetBytesIn - before.assetBytesIn)
            mac.sendToPhone(SlotState.serializer(), SlotState(2L, false, false))
            runCurrent()
            assertEquals(false, engine.state.value.macs.single().slot?.active)
            val slot = async { engine.takeSlot(mac.macId) }
            runCurrent()
            assertFalse(slot.isCompleted)
            mac.sendToPhone(SlotState.serializer(), SlotState(3L, true, false))
            runCurrent()
            slot.await()

            val traffic = engine.trafficObserver
            val baseline = local.trafficLedger().daily.single()
            traffic.onBytesSent("topic", 100, 122, false)
            traffic.onBytesSent("topic", 70, 92, true)
            traffic.onBytesReceived("topic", 50, 72, false)
            val bucket = local.trafficLedger().daily.single()
            assertEquals(164L, bucket.totalWireBytes - baseline.totalWireBytes)
            assertEquals(120L, bucket.totalPayloadBytes - baseline.totalPayloadBytes)
            assertEquals(baseline.totalAssetBytes, bucket.totalAssetBytes)
            assertEquals(1L, bucket.msgsOut - baseline.msgsOut)
            val file = File(root, "traffic-ledger.json")
            assertFalse(file.exists())
            assertTrue(file.mkdir())
            engine.persistTraffic()
            assertTrue(engine.state.value.trafficStorageIssue)
            assertTrue(file.delete())
            engine.persistTraffic()
            assertFalse(engine.state.value.trafficStorageIssue)
            assertEquals(bucket, LocalStore(root).trafficLedger().daily.single())
            val revision = engine.state.value.historyRevision
            engine.forgetAll()
            runCurrent()
            assertTrue(engine.state.value.macs.isEmpty())
            assertTrue(engine.state.value.historyRevision > revision)
            assertEquals(bucket, LocalStore(root).trafficLedger().daily.single())
        } finally {
            engine.close()
            mac.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun endToEndPairingHandshakeSyncRequestsAgentsMarksAwayTodosHistoryTransfersAndBackgroundService() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempRoot = Files.createTempDirectory("askhuman-engine-it").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
            val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
            mac.start(scope)

            val vault = Vault(InMemorySecretStore())
            val localStore = LocalStore(tempRoot)
            val phoneClient = broker.makeClient()
            val engine = PhoneEngine(
                vault = vault,
                localStore = localStore,
                brokerClient = phoneClient,
                scope = scope,
                clock = clock,
                initialConfig = EngineConfig(
                    deviceName = "Pixel 9",
                    deviceIcon = "android",
                    appVersion = "1.0.0",
                    allowPlainLoopback = true,
                    settleDelayMs = 100L,
                    replyTimeoutMs = 3_000L,
                ),
            )
            val appStore = AppStore(engine, scope, clock)
            val todosStore = TodosStore(engine, scope, clock)
            val events = CopyOnWriteArrayList<EngineEvent>()
            val evJob = scope.launch { engine.events.collect { events.add(it) } }

            engine.start()
            engine.setUiForeground(true)
            engine.setServiceActive(true)

            // 1. Pair over encrypted ticket channel -> verifies SAS, persists PairingRecord in Vault, completes Hello + compressed AgentsSnapshot.
            engine.startPairing(mac.pairCode().encode())
            awaitUntil {
                engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE &&
                    engine.state.value.agents.isNotEmpty()
            }
            assertEquals("Studio Mac", vault.pairing(mac.macId)?.macName)
            assertEquals("claude:s1", engine.state.value.agents.first().agentKey)
            assertTrue(mac.receivedTypes.contains(PairDone.TYPE))
            assertTrue(mac.receivedTypes.contains(Hello.TYPE))

            // Verify phone announced foreground presence fg=1 on retained topic.
            awaitUntil {
                val raw = broker.retainedPayload(Wire.topicPresence("acct1", vault.phoneId()))
                raw != null && raw.toString(Charsets.UTF_8).contains("\"fg\":1")
            }

            // 2. Request lifecycle + gap resync + outbox answer + history record.
            val reqView = RequestView(
                id = "req-1",
                sequence = 1L,
                kind = "ask",
                createdAt = clock.nowMs() - 10_000L,
                agent = AgentRef("claude", "Claude Code"),
                project = ProjectRef("p1", "AskHuman"),
                sessionTitle = "Refactor gateway",
                agentKey = "claude:s1",
                source = "mcp",
                contentHash = "hash-1",
                ask = AskView(
                    isMarkdown = true,
                    message = MessageView("Choose approach", emptyList()),
                    questions = listOf(QuestionView("Which?", listOf(OptionView("Option A", recommended = true)))),
                    selectOnly = false,
                    single = true,
                ),
            )
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 2L, request = reqView, full = true))
            awaitUntil { engine.state.value.inbox.any { it.requestId == "req-1" } }
            awaitUntil { events.any { it is EngineEvent.RequestArrived && it.requestId == "req-1" && !it.inBackgroundService } }

            // Send out-of-order rev 4 -> must trigger resync("inbox").
            mac.sendToPhone(RequestResolved.serializer(), RequestResolved(rev = 4L, requestId = "missing", how = "expired"))
            awaitUntil { mac.receivedTypes.contains(Resync.TYPE) }

            // Mark seen & submit answer -> Mac responds with AnswerAck("accepted") -> moves to history!
            mac.onMessage = { plain, _ ->
                when (plain.t) {
                    AnswerSubmit.TYPE -> {
                        val sub = plain.body(AnswerSubmit.serializer(), AnswerSubmit.TYPE)
                        mac.sendToPhone(AnswerAck.serializer(), AnswerAck(sub.clientMsgId, sub.requestId, "accepted"))
                    }
                    ConfirmDecide.TYPE -> {
                        val dec = plain.body(ConfirmDecide.serializer(), ConfirmDecide.TYPE)
                        mac.sendToPhone(ConfirmAck.serializer(), ConfirmAck(dec.clientMsgId, dec.requestId, "accepted"))
                    }
                    InterjectSend.TYPE -> {
                        val ij = plain.body(InterjectSend.serializer(), InterjectSend.TYPE)
                        mac.sendToPhone(InterjectAck.serializer(), InterjectAck(ij.clientMsgId, ij.agentKey, "queued", pending = 1L))
                    }
                    SessionEdit.TYPE -> {
                        val ed = plain.body(SessionEdit.serializer(), SessionEdit.TYPE)
                        if (ed.op == SessionEditOp.SET_MARK) {
                            mac.sendToPhone(SessionEditResult.serializer(), SessionEditResult(ed.clientMsgId, ed.agentKey, ed.op, ok = true, mark = ed.mark))
                        } else {
                            mac.sendToPhone(
                                SessionEditResult.serializer(),
                                SessionEditResult(
                                    ed.clientMsgId,
                                    ed.agentKey,
                                    ed.op,
                                    ok = true,
                                    title = SessionTitleView(ed.title!!, listOf(SessionTitleLayer("askhuman", "done", "saved"))),
                                ),
                            )
                        }
                    }
                    AwaySet.TYPE -> {
                        val aw = plain.body(AwaySet.serializer(), AwaySet.TYPE)
                        mac.sendToPhone(
                            AwayState.serializer(),
                            AwayState(
                                rev = if (aw.on) 1L else 2L,
                                global = if (aw.on) AwayGlobal(clock.nowMs(), aw.note, 0) else null,
                            ),
                        )
                    }
                    TodoProjectsGet.TYPE -> {
                        mac.sendToPhone(
                            TodoProjects.serializer(),
                            TodoProjects(
                                rev = 1L,
                                mode = "local",
                                projects = listOf(TodoProjectRow("proj1", "AskHuman", pending = 1L)),
                            ),
                        )
                    }
                    TodoListGet.TYPE -> {
                        val get = plain.body(TodoListGet.serializer(), TodoListGet.TYPE)
                        mac.sendToPhone(
                            ProjectTodos.serializer(),
                            ProjectTodos(
                                id = get.id,
                                found = true,
                                rev = 1L,
                                name = "AskHuman",
                                pending = listOf(TodoItem("t1", "Ship Android", clock.nowMs())),
                            ),
                        )
                    }
                    TodoOperation.TYPE -> {
                        val op = plain.body(TodoOperation.serializer(), TodoOperation.TYPE)
                        mac.sendToPhone(
                            TodoAck.serializer(),
                            TodoAck(
                                clientMsgId = op.clientMsgId,
                                status = "ok",
                                todoId = "t2",
                                list = ProjectTodos(
                                    id = op.id,
                                    found = true,
                                    rev = 2L,
                                    name = "AskHuman",
                                    pending = listOf(
                                        TodoItem("t1", "Ship Android", clock.nowMs()),
                                        TodoItem("t2", op.text ?: "", clock.nowMs()),
                                    ),
                                ),
                            ),
                        )
                    }
                    TodoGet.TYPE -> {
                        val g = plain.body(TodoGet.serializer(), TodoGet.TYPE)
                        mac.sendToPhone(
                            TodoDetail.serializer(),
                            TodoDetail(
                                todoId = g.todoId,
                                found = true,
                                rev = 2L,
                                state = "pending",
                                project = TodoDetailProject("proj1", "AskHuman"),
                                text = "Ship Android",
                                createdAtMs = clock.nowMs(),
                            ),
                        )
                    }
                    SessionHistoryGet.TYPE -> {
                        val hg = plain.body(SessionHistoryGet.serializer(), SessionHistoryGet.TYPE)
                        mac.sendToPhone(
                            SessionHistory.serializer(),
                            SessionHistory(
                                reqId = hg.reqId,
                                agentKey = hg.agentKey,
                                items = listOf(
                                    SessionExchange("old-1", clock.nowMs() - 5_000L, channel = "ios", message = "Earlier", qs = listOf(SessionQuestion("Q?"))),
                                ),
                                more = false,
                                titleHistory = listOf(
                                    SessionTitleChange(clock.nowMs() - 20_000L, "Legacy migration", "backfill"),
                                    SessionTitleChange(clock.nowMs() - 1_000L, "Refactor gateway", "manual"),
                                ),
                            ),
                        )
                    }
                    TaskCreate.TYPE -> {
                        val tc = plain.body(TaskCreate.serializer(), TaskCreate.TYPE)
                        mac.sendToPhone(TaskStatus.serializer(), TaskStatus(tc.clientMsgId, "watching", agentKey = "codex:new1", launchTarget = "terminal"))
                    }
                    AssetGet.TYPE -> {
                        val ag = plain.body(AssetGet.serializer(), AssetGet.TYPE)
                        val bytes = "hello-attachment-bytes".toByteArray()
                        // Simulate Mac falling back to variant="original" when preview requested!
                        mac.sendBlobToPhone(
                            AssetChunk.serializer(),
                            AssetChunk(
                                assetId = ag.assetId,
                                index = 0L,
                                total = 1L,
                                size = bytes.size.toLong(),
                                sha256 = Bytes.sha256Hex(bytes),
                                variant = if (ag.variant == "preview") "original" else null,
                            ),
                            bytes,
                        )
                    }
                }
            }

            engine.markSeen(mac.macId, "req-1")
            engine.submitAnswer(mac.macId, "req-1", "send", listOf(AnswerItem(0, listOf(0), "Go with A")))
            awaitUntil { engine.state.value.inbox.isEmpty() && engine.history().size == 1 }

            // 3. Watch + lean watch merge + Interject + NewTask with blob upload.
            engine.watch(mac.macId, "claude:s1", open = true)
            awaitUntil { mac.receivedTypes.contains(WatchOpen.TYPE) }
            mac.sendToPhone(
                WatchFrame.serializer(),
                WatchFrame(
                    agentKey = "claude:s1",
                    seq = 1L,
                    frame = buildJsonObject {
                        put("phase", "working")
                        putJsonObject("latestText") {
                            put("id", "t1")
                            put("revision", "r1")
                            put("kind", "thinking")
                            put("text", "Checking tests")
                        }
                    },
                ),
            )
            mac.sendToPhone(
                WatchFrame.serializer(),
                WatchFrame(
                    agentKey = "claude:s1",
                    seq = 2L,
                    frame = buildJsonObject {
                        put("phase", "working")
                        putJsonObject("latestText") {
                            put("same", true)
                            put("kind", "thinking")
                            put("revision", "r1")
                        }
                    },
                ),
            )
            awaitUntil { engine.state.value.watches[AgentItem.key(mac.macId, "claude:s1")]?.seq == 2L }
            assertEquals("Checking tests", engine.state.value.watches[AgentItem.key(mac.macId, "claude:s1")]?.frame?.latestText?.text)

            val ijOutcome = engine.sendInterject(mac.macId, "claude:s1", "Add tests too")
            assertEquals("queued", ijOutcome.status)
            assertEquals(1, ijOutcome.pending)

            val uploadPayload = ByteArray(256) { it.toByte() }
            val taskId = engine.createTask(
                mac.macId,
                TaskDraft(
                    workspaceId = "w1",
                    workspaceName = "AskHuman",
                    agentKind = "codex",
                    agentLabel = "Codex",
                    permission = "default",
                    files = listOf(UploadSource("shot.png", "image/png", uploadPayload, isImage = true)),
                    text = "Verify Android build",
                ),
            )
            awaitUntil { engine.state.value.tasks.firstOrNull { it.id == taskId }?.stage == "watching" }
            assertEquals(1, mac.receivedUploads.size)
            assertArrayEquals(uploadPayload, mac.receivedUploads.values.first())

            // 4. Session Marks (monotonic rev) & session.edit (mark + title).
            mac.sendToPhone(MarksState.serializer(), MarksState(rev = 5L, marks = listOf(MarkEntry("claude:s1", "i:rocket", "teal", "Ship", clock.nowMs()))))
            awaitUntil { engine.state.value.marks.mark(mac.macId, "claude:s1")?.glyph == "i:rocket" }
            // Stale rev 4 must be ignored.
            mac.sendToPhone(MarksState.serializer(), MarksState(rev = 4L, marks = emptyList()))
            delay(50L)
            assertEquals("i:rocket", engine.state.value.marks.mark(mac.macId, "claude:s1")?.glyph)
            val savedMark = engine.editSessionMark(mac.macId, "claude:s1", MarkView("A", "blue", "Android"))
            assertEquals("A", savedMark?.glyph)
            val savedTitle = engine.editSessionTitle(mac.macId, "claude:s1", "Android parity")
            assertEquals("Android parity", savedTitle.title)

            // 5. Away mode & endAllAway.
            engine.setAway(mac.macId, on = true, note = "At lunch")
            awaitUntil { engine.state.value.awayOverview.isGlobal }
            assertEquals("At lunch", engine.state.value.awayOverview.note)
            engine.endAllAway()
            awaitUntil { !engine.state.value.awayOverview.isGlobal }

            // 6. TodosStore + TodoRef detail + SessionHistory + former-title search in AppStore.
            todosStore.refresh()
            assertEquals(TodoLoadState.Loaded, todosStore.uiState.value.loadState)
            val list = todosStore.loadList(mac.macId, "proj1")
            assertEquals(1, list.pending.size)
            assertTrue(todosStore.applyMutation(mac.macId, "proj1", TodoMutation.Add("local-1", "Test emulator")))
            assertEquals(2, todosStore.uiState.value.listsByKey[TodosStore.key(mac.macId, "proj1")]?.pending?.size)
            val detail = todosStore.loadTodoDetail(mac.macId, "t1")
            assertEquals("Ship Android", detail.text)

            val historyPage = engine.sessionHistory(mac.macId, "claude:s1", clock.nowMs())
            assertEquals(1, historyPage.items.size)
            appStore.reloadHistoryAndTimelines()
            val formerMatches = appStore.snapshot.value.searchHistory("Legacy migration")
            assertEquals(1, formerMatches.size)
            assertEquals("Legacy migration", formerMatches.first().matchedFormerTitle)

            // 7. Asset download with preview->original fallback + local disk cache hit.
            val assetId = Bytes.newId()
            val assetRef = AssetRef(assetId, "pic.png", 22L, "image/png", isImage = true, preview = true)
            val viewable = engine.downloadForViewing(mac.macId, assetRef)
            assertFalse("Mac returned original fallback", viewable.isPreview)
            assertEquals("hello-attachment-bytes", viewable.file.readText())

            engine.todoWatch(mac.macId, true)
            // 8. Android Foreground Service behavior: backgrounding UI keeps MQTT alive (fg=1)
            //    while closing WatchOpen and TodoWatch, and live RequestNew still arrives marked inBackgroundService=true!
            mac.receivedTypes.clear()
            engine.setUiForeground(false)
            awaitUntil { mac.receivedTypes.contains(WatchClose.TYPE) && mac.receivedTypes.contains(TodoWatch.TYPE) }
            assertTrue("MQTT must stay connected while serviceActive=true", engine.state.value.phase is ConnectionPhase.Connected)

            val bgReq = reqView.copy(id = "req-bg", contentHash = "hash-bg")
            mac.sendToPhone(InboxSnapshot.serializer(), InboxSnapshot(epoch = mac.epoch, rev = 10L, items = emptyList()))
            awaitUntil { engine.state.value.inbox.isEmpty() }
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 11L, request = bgReq, full = true))
            awaitUntil { events.any { it is EngineEvent.RequestArrived && it.requestId == "req-bg" && it.inBackgroundService } }

            // A reconnect can deliver both inline requests and summaries that require a full view.
            val quiet = reqView.copy(id = "quiet", ask = reqView.ask!!.copy(isNote = true))
            val loud = quiet.copy(id = "loud", noteAlert = true)
            val stub = quiet.copy(id = "stub")
            fun summary(view: RequestView) = RequestSummary(
                id = view.id,
                kind = view.kind,
                project = view.project,
                agent = view.agent,
                createdAt = view.createdAt,
                preview = view.previewLine(),
                contentHash = view.contentHash,
                size = 64,
                noteAlert = view.noteAlert,
            )
            val snapshot = InboxSnapshot(
                epoch = mac.epoch,
                rev = 13L,
                items = listOf(bgReq, quiet, loud).map(::summary),
                inlineViews = listOf(bgReq, loud),
            )
            mac.sendToPhone(InboxSnapshot.serializer(), snapshot)
            awaitUntil { engine.state.value.inbox.size == 3 }
            mac.sendToPhone(InboxSnapshot.serializer(), snapshot)
            mac.sendToPhone(RequestFull.serializer(), RequestFull(quiet))
            mac.sendToPhone(RequestFull.serializer(), RequestFull(quiet))
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 14L, request = stub, full = false))
            awaitUntil { events.any { it is EngineEvent.RequestArrived && it.requestId == stub.id } }
            val background = events.filterIsInstance<EngineEvent.RequestArrived>().filter { it.inBackgroundService }
            assertEquals(listOf("req-bg", "loud", "quiet", "stub"), background.map { it.requestId })
            assertEquals(listOf(false, false, true, true), background.map { it.glowOnly })

            mac.receivedTypes.clear()
            engine.setUiForeground(true)
            awaitUntil { WatchOpen.TYPE in mac.receivedTypes && TodoWatch.TYPE in mac.receivedTypes }
            val resumed = reqView.copy(id = "resumed", contentHash = "hash-resumed")
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 15L, request = resumed, full = true))
            val follow = FollowEvent("claude:s1", "waiting", "Review", "SampleApp", "Check results")
            mac.sendToPhone(FollowEvent.serializer(), follow)
            awaitUntil {
                events.any { it is EngineEvent.RequestArrived && it.requestId == resumed.id && !it.inBackgroundService } &&
                    events.any { it is EngineEvent.FollowEventReceived && it.event == follow && !it.inBackgroundService }
            }

            assertTrue("Wire contract violations: ${mac.wireViolations}", mac.wireViolations.isEmpty())
            evJob.cancel()
            engine.close()
            mac.close()
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun outboxTimeoutRetryFreshEnvelopeIdReconnectReplayConfirmAndOfflineRemove() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempRoot = Files.createTempDirectory("askhuman-engine-outbox").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
            val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
            mac.start(scope)

            val vault = Vault(InMemorySecretStore())
            val localStore = LocalStore(tempRoot)
            val engine = PhoneEngine(
                vault = vault,
                localStore = localStore,
                brokerClient = broker.makeClient(),
                scope = scope,
                clock = clock,
                initialConfig = EngineConfig(
                    deviceName = "Pixel 9",
                    appVersion = "1.0.0",
                    allowPlainLoopback = true,
                    settleDelayMs = 50L,
                    replyTimeoutMs = 200L,
                ),
            )
            val appStore = AppStore(engine, scope, clock)
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            awaitUntil { engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE }

            val askReq = RequestView(
                id = "req-timeout",
                sequence = 1L,
                kind = "ask",
                createdAt = clock.nowMs(),
                agent = AgentRef("claude", "Claude Code"),
                project = ProjectRef("p1", "AskHuman"),
                agentKey = "claude:s1",
                source = "mcp",
                contentHash = "h-to",
                ask = AskView(
                    isMarkdown = true,
                    message = MessageView("Confirm deploy?", emptyList()),
                    questions = listOf(QuestionView("Proceed?", listOf(OptionView("Yes", recommended = true)))),
                    selectOnly = false,
                    single = true,
                ),
            )
            val confirmReq = RequestView(
                id = "req-confirm",
                sequence = 2L,
                kind = "confirm",
                createdAt = clock.nowMs() + 1L,
                agent = AgentRef("claude", "Claude Code"),
                project = ProjectRef("p1", "AskHuman"),
                agentKey = "claude:s2",
                source = "mcp",
                contentHash = "h-cf",
                confirm = ConfirmView(
                    title = "Run command",
                    context = emptyList(),
                    detail = ConfirmDetailView("Clean build", "`rm -rf build`"),
                    choices = listOf(ConfirmChoiceView(wireIndex = 0, label = "Allow", description = "Run once", role = "primary", recommended = true)),
                    submitLabel = "Confirm",
                    expiresAt = clock.nowMs() + 60_000L,
                ),
            )
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 2L, request = askReq, full = true))
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 3L, request = confirmReq, full = true))
            awaitUntil { engine.state.value.inbox.size == 2 }

            // AppStore neighbors & filters.
            awaitUntil { appStore.snapshot.value.orderedRows.size == 2 }
            val rows = appStore.snapshot.value.orderedRows
            assertEquals(null to rows[1].id, appStore.snapshot.value.neighbors(rows[0].id))
            assertEquals(rows[0].id to null, appStore.snapshot.value.neighbors(rows[1].id))
            appStore.setFilter(InboxFilter(type = InboxTypeFilter.CONFIRMATIONS))
            assertEquals(1, appStore.snapshot.value.orderedRows.size)
            assertEquals("req-confirm", appStore.snapshot.value.orderedRows.first().anchor.requestId)
            appStore.setFilter(InboxFilter())

            // Mac drops first AnswerSubmit ack -> hits replyTimeoutMs -> RequestState.Failed("timeout").
            val seenSubmitPlains = CopyOnWriteArrayList<Plain>()
            var acceptNextAnswer = false
            mac.onMessage = { plain, _ ->
                when (plain.t) {
                    AnswerSubmit.TYPE -> {
                        seenSubmitPlains.add(plain)
                        if (acceptNextAnswer) {
                            val sub = plain.body(AnswerSubmit.serializer(), AnswerSubmit.TYPE)
                            mac.sendToPhone(AnswerAck.serializer(), AnswerAck(sub.clientMsgId, sub.requestId, "accepted"))
                        }
                    }
                    ConfirmDecide.TYPE -> {
                        val dec = plain.body(ConfirmDecide.serializer(), ConfirmDecide.TYPE)
                        mac.sendToPhone(ConfirmAck.serializer(), ConfirmAck(dec.clientMsgId, dec.requestId, "accepted"))
                    }
                }
            }

            val clientMsgId = engine.submitAnswer(mac.macId, "req-timeout", "send", listOf(AnswerItem(0, listOf(0))))
            awaitUntil {
                engine.state.value.inbox.firstOrNull { it.requestId == "req-timeout" }?.state is RequestState.Failed
            }
            val failed = engine.state.value.inbox.first { it.requestId == "req-timeout" }.state as RequestState.Failed
            assertEquals(clientMsgId, failed.clientMsgId)
            assertEquals("timeout", failed.reason)

            // Retry must preserve clientMsgId for Mac idempotency while issuing a FRESH Plain.i envelope ID!
            acceptNextAnswer = true
            engine.retrySubmission(clientMsgId)
            awaitUntil { engine.state.value.inbox.none { it.requestId == "req-timeout" } }
            assertEquals(2, seenSubmitPlains.size)
            assertTrue(
                "Retry must use a fresh Plain.i so Mac ReplayTable does not drop it",
                seenSubmitPlains[0].i != seenSubmitPlains[1].i,
            )
            val body0 = seenSubmitPlains[0].body(AnswerSubmit.serializer(), AnswerSubmit.TYPE)
            val body1 = seenSubmitPlains[1].body(AnswerSubmit.serializer(), AnswerSubmit.TYPE)
            assertEquals(clientMsgId, body0.clientMsgId)
            assertEquals(clientMsgId, body1.clientMsgId)

            // ConfirmDecide / ConfirmAck flow + AppStore EndedRequestBanner countdown & pauseEndedCountdownToStay.
            appStore.setViewingRequest(InboxItem.key(mac.macId, "req-confirm"))
            mac.sendToPhone(RequestResolved.serializer(), RequestResolved(rev = 4L, requestId = "req-confirm", how = "answered", by = "Mac"))
            awaitUntil { appStore.snapshot.value.endedBanner != null }
            assertEquals(HistoryOutcome.ANSWERED, appStore.snapshot.value.endedBanner?.outcome)
            awaitUntil { appStore.snapshot.value.engine.inbox.isEmpty() }
            assertEquals(confirmReq, appStore.snapshot.value.rowForMember(InboxItem.key(mac.macId, confirmReq.id))?.displayed?.view)
            appStore.pauseEndedCountdownToStay()
            assertTrue(appStore.snapshot.value.endedBanner?.staying == true)
            appStore.setViewingRequest(null)
            assertEquals(null, appStore.snapshot.value.endedBanner)
            assertEquals(null, appStore.snapshot.value.rowForMember(InboxItem.key(mac.macId, confirmReq.id)))

            // Send another confirm request, verify ConfirmDecide -> ConfirmAck("accepted") moves it to history.
            val confirmReq2 = confirmReq.copy(id = "req-confirm-2", sequence = 3L, contentHash = "h-cf-2")
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 5L, request = confirmReq2, full = true))
            awaitUntil { engine.state.value.inbox.any { it.requestId == "req-confirm-2" } }
            engine.submitConfirm(mac.macId, "req-confirm-2", wireIndex = 0, dismiss = false, input = null)
            awaitUntil { engine.state.value.inbox.none { it.requestId == "req-confirm-2" } }

            val storedConfirm = LocalStore(tempRoot).history().single { it.request.id == confirmReq2.id }
            assertEquals("Allow", storedConfirm.confirmChoice)
            assertEquals(0, storedConfirm.confirmWireIndex)
            val dismiss = confirmReq.copy(id = "dismiss", contentHash = "dismiss")
            mac.sendToPhone(RequestNew.serializer(), RequestNew(6L, dismiss, true))
            awaitUntil { engine.state.value.inbox.any { it.requestId == dismiss.id } }
            engine.submitConfirm(mac.macId, dismiss.id, wireIndex = null, dismiss = true, input = null)
            awaitUntil { engine.state.value.inbox.none { it.requestId == dismiss.id } }
            assertEquals(HistoryOutcome.CANCELLED, engine.history().single { it.request.id == dismiss.id }.outcome)

            // Add an offline request, verify removeRequestForNow hides it while offline and restores on InboxSnapshot!
            val reqOffline = askReq.copy(id = "req-offline", sequence = 4L, contentHash = "h-off")
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 7L, request = reqOffline, full = true))
            awaitUntil { engine.state.value.inbox.any { it.requestId == "req-offline" } }
            mac.publishOnline(false)
            awaitUntil { engine.state.value.macs.first().link == MacLink.MAC_OFFLINE }
            engine.removeRequestForNow(mac.macId, "req-offline")
            assertTrue(engine.state.value.inbox.none { it.requestId == "req-offline" })

            // When Mac comes back online and sends InboxSnapshot including req-offline, it reappears!
            mac.publishOnline(true)
            awaitUntil { engine.state.value.macs.first().link == MacLink.ONLINE }
            mac.sendToPhone(
                InboxSnapshot.serializer(),
                InboxSnapshot(
                    epoch = mac.epoch,
                    rev = 7L,
                    items = listOf(
                        RequestSummary(
                            id = "req-offline",
                            kind = "ask",
                            project = reqOffline.project,
                            agent = reqOffline.agent,
                            createdAt = reqOffline.createdAt,
                            preview = "Confirm deploy?",
                            contentHash = "h-off",
                            size = 64L,
                        ),
                    ),
                    inlineViews = listOf(reqOffline),
                ),
            )
            awaitUntil { engine.state.value.inbox.any { it.requestId == "req-offline" } }

            // Submit answer with timeout -> discardSubmission restores Pending state cleanly.
            acceptNextAnswer = false
            val failedId = engine.submitAnswer(mac.macId, "req-offline", "send", listOf(AnswerItem(0, listOf(0))))
            awaitUntil {
                engine.state.value.inbox.firstOrNull { it.requestId == "req-offline" }?.state is RequestState.Failed
            }
            engine.discardSubmission(failedId)
            assertEquals(RequestState.Pending, engine.state.value.inbox.first { it.requestId == "req-offline" }.state)

            engine.close()
            mac.close()
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun htmlGearBlockReuseAndTrafficSyncEndToEnd() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempRoot = Files.createTempDirectory("askhuman-engine-html-traffic").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
            val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
            mac.start(scope)

            val vault = Vault(InMemorySecretStore())
            val localStore = LocalStore(tempRoot)
            val phoneClient = broker.makeClient()
            val engine = PhoneEngine(
                vault = vault,
                localStore = localStore,
                brokerClient = phoneClient,
                scope = scope,
                clock = clock,
                initialConfig = EngineConfig(
                    deviceName = "Pixel 9",
                    appVersion = "1.0.0",
                    allowPlainLoopback = true,
                    settleDelayMs = 50L,
                    replyTimeoutMs = 3_000L,
                ),
            )
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            awaitUntil { engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE }

            // Build two large (>192 KiB) HTML files sharing four 50 KiB blocks (<=64 KiB each) and differing in tail block.
            val sharedBlocks = List(4) { b -> ByteArray(50_000) { ((it * 31 + b * 7) and 0x7F).toByte() } }
            val sharedPrefix = sharedBlocks.fold(ByteArray(0)) { acc, blk -> acc + blk }
            val tailV1 = ByteArray(10_000) { 0x31 }
            val tailV2 = ByteArray(10_000) { 0x32 }
            val htmlV1 = sharedPrefix + tailV1
            val htmlV2 = sharedPrefix + tailV2

            fun encodeManifest(blocks: List<ByteArray>): ByteArray {
                val out = ByteArray(blocks.size * 36)
                blocks.forEachIndexed { idx, data ->
                    val off = idx * 36
                    val sz = data.size
                    out[off] = ((sz ushr 24) and 0xFF).toByte()
                    out[off + 1] = ((sz ushr 16) and 0xFF).toByte()
                    out[off + 2] = ((sz ushr 8) and 0xFF).toByte()
                    out[off + 3] = (sz and 0xFF).toByte()
                    System.arraycopy(Bytes.sha256(data), 0, out, off + 4, 32)
                }
                return out
            }

            val htmlId1 = Bytes.newId()
            val htmlId2 = Bytes.newId()
            val filesById = mapOf(
                htmlId1 to (htmlV1 to encodeManifest(sharedBlocks + listOf(tailV1))),
                htmlId2 to (htmlV2 to encodeManifest(sharedBlocks + listOf(tailV2))),
            )
            val requestedRanges = CopyOnWriteArrayList<Pair<String, List<com.naituw.humaninloop.protocol.HtmlRange>>>()
            var sawTrafficWant = false
            val zdt = java.time.Instant.ofEpochMilli(clock.nowMs()).atZone(java.time.ZoneOffset.UTC)
            val currentMonth = "%04d-%02d".format(zdt.year, zdt.monthValue)

            mac.onMessage = { plain, _ ->
                when (plain.t) {
                    HtmlGet.TYPE -> {
                        val hg = plain.body(HtmlGet.serializer(), HtmlGet.TYPE)
                        requestedRanges.add(hg.assetId to hg.ranges)
                        val (bytes, manifest) = filesById[hg.assetId]!!
                        if (hg.ranges.isEmpty()) {
                            mac.sendBlobToPhone(
                                HtmlChunk.serializer(),
                                HtmlChunk(
                                    assetId = hg.assetId,
                                    ticket = hg.ticket,
                                    index = 0,
                                    total = 1,
                                    deflated = false,
                                    sha256 = Bytes.sha256Hex(bytes),
                                ),
                                manifest,
                            )
                        } else {
                            val combined = hg.ranges.fold(ByteArray(0)) { acc, r ->
                                acc + bytes.copyOfRange(r.start, r.start + r.size)
                            }
                            val deflated = RawDeflate.compress(combined)
                            mac.sendBlobToPhone(
                                HtmlChunk.serializer(),
                                HtmlChunk(
                                    assetId = hg.assetId,
                                    ticket = hg.ticket,
                                    index = 0,
                                    total = 1,
                                    deflated = true,
                                ),
                                deflated,
                            )
                        }
                    }
                    TrafficSync.TYPE -> {
                        val ts = plain.body(TrafficSync.serializer(), TrafficSync.TYPE)
                        if (ts.want) {
                            sawTrafficWant = true
                            val brokerId = TrafficRecord.brokerId("localhost")
                            mac.sendToPhone(
                                TrafficSync.serializer(),
                                TrafficSync(
                                    records = listOf(
                                        TrafficRecord(
                                            deviceKind = "mac",
                                            broker = brokerId,
                                            month = currentMonth,
                                            macId = mac.macId,
                                            bytesIn = 12_345L,
                                            bytesOut = 67_890L,
                                            msgsIn = 10L,
                                            msgsOut = 20L,
                                            updatedAt = clock.nowMs(),
                                        ),
                                    ),
                                    want = false,
                                ),
                            )
                        }
                    }
                }
            }

            // 1. Download html-1: fetches manifest + full 210,000 bytes, records Gear blocks into CoreStore HtmlBlockCache!
            val asset1 = AssetRef(htmlId1, "report-v1.html", htmlV1.size.toLong(), "text/html", isImage = false, sha256 = Bytes.sha256Hex(htmlV1))
            val res1 = engine.downloadForViewing(mac.macId, asset1)
            assertArrayEquals(htmlV1, res1.file.readBytes())

            // 2. Download html-2: reuses the 200,000-byte sharedPrefix from disk cache and ONLY fetches the 10,000-byte tailV2!
            val asset2 = AssetRef(htmlId2, "report-v2.html", htmlV2.size.toLong(), "text/html", isImage = false, sha256 = Bytes.sha256Hex(htmlV2))
            val res2 = engine.downloadForViewing(mac.macId, asset2)
            assertArrayEquals(htmlV2, res2.file.readBytes())
            val html2Ranges = requestedRanges.filter { it.first == htmlId2 && it.second.isNotEmpty() }.flatMap { it.second }
            assertEquals(1, html2Ranges.size)
            assertEquals(sharedPrefix.size, html2Ranges[0].start)
            assertEquals(tailV2.size, html2Ranges[0].size)

            // 3. TrafficSync: refreshTraffic sends want=true, merges Mac's traffic record into EngineState.brokerTraffic.
            engine.trafficObserver.onBytesSent("ah/acct1/u/m", 500, 520, true)
            engine.refreshTraffic()
            awaitUntil {
                sawTrafficWant &&
                    (engine.state.value.brokerTraffic?.totalBytesOut ?: 0L) >= 67_890L
            }
            val bt = engine.state.value.brokerTraffic!!
            assertTrue(bt.totalBytesIn >= 12_345L)
            assertTrue(bt.totalBytesOut >= 67_890L)
            assertEquals(2, bt.records.size)

            engine.close()
            mac.close()
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun multiChunkUploadWindowingHtmlChangedFallbackAndRePairingPreserveAlias() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempRoot = Files.createTempDirectory("askhuman-engine-interop").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
            val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
            mac.start(scope)

            val vault = Vault(InMemorySecretStore())
            val localStore = LocalStore(tempRoot)
            val engine = PhoneEngine(
                vault = vault,
                localStore = localStore,
                brokerClient = broker.makeClient(),
                scope = scope,
                clock = clock,
                initialConfig = EngineConfig(
                    deviceName = "Pixel 9",
                    appVersion = "1.0.0",
                    allowPlainLoopback = true,
                    settleDelayMs = 50L,
                    replyTimeoutMs = 3_000L,
                ),
            )
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            awaitUntil { engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE }

            // 1. Multi-chunk 1 MiB (6 chunks > UPLOAD_ACK_EVERY_CHUNKS=4) blob upload over real rolling ACK cadence.
            val reqView = RequestView(
                id = "req-upload",
                sequence = 1L,
                kind = "ask",
                createdAt = clock.nowMs(),
                agent = AgentRef("claude", "Claude Code"),
                project = ProjectRef("p1", "AskHuman"),
                agentKey = "claude:s1",
                source = "mcp",
                contentHash = "h-up",
                ask = AskView(
                    isMarkdown = true,
                    message = MessageView("Attach screenshot", emptyList()),
                    questions = listOf(QuestionView("Upload", emptyList())),
                    selectOnly = false,
                    single = true,
                ),
            )
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 2L, request = reqView, full = true))
            awaitUntil { engine.state.value.inbox.any { it.requestId == "req-upload" } }

            val bigPhoto = ByteArray(1_048_576) { ((it * 13 + 5) and 0xFF).toByte() } // 6 chunks of 192 KiB
            val stableId = Bytes.newId()
            val source = UploadSource("large.jpg", "image/jpeg", bigPhoto, isImage = true, draftAttachmentId = stableId)
            val uploadId = engine.upload(mac.macId, "req-upload", source)
            assertEquals(stableId, uploadId)
            assertArrayEquals(bigPhoto, mac.receivedUploads[uploadId])
            // Expect exactly 3 ACKs: begin (0) + chunk 4 (next=4) + final chunk 6 (complete).
            assertEquals(3, mac.uploadAckCountByUpload[uploadId])
            val chunks = mac.receivedPlains.count { it.t == UploadChunk.TYPE }
            assertEquals(stableId, engine.upload(mac.macId, "req-upload", source.copy()))
            assertEquals(chunks, mac.receivedPlains.count { it.t == UploadChunk.TYPE })
            engine.cancelUpload(mac.macId, uploadId)
            awaitUntil { mac.receivedPlains.any { it.t == UploadCancel.TYPE } }
            val cancel = mac.receivedPlains.single { it.t == UploadCancel.TYPE }
            assertEquals(stableId, cancel.body(UploadCancel.serializer(), UploadCancel.TYPE).uploadId)

            // 2. HTML download receiving AssetError("changed") automatically falls back to ordinary AssetGet!
            val changedHtmlId = Bytes.newId()
            val updatedHtml = ByteArray(205_000) { ((it * 7) and 0x7F).toByte() }
            mac.onMessage = { plain, _ ->
                when (plain.t) {
                    HtmlGet.TYPE -> {
                        val hg = plain.body(HtmlGet.serializer(), HtmlGet.TYPE)
                        mac.sendToPhone(AssetError.serializer(), AssetError(hg.assetId, "changed"))
                    }
                    AssetGet.TYPE -> {
                        val ag = plain.body(AssetGet.serializer(), AssetGet.TYPE)
                        val chunkSize = Wire.ASSET_CHUNK_BYTES
                        val total = ((updatedHtml.size + chunkSize - 1) / chunkSize).toLong()
                        for (idx in ag.from until minOf(total, ag.from + ag.count)) {
                            val start = (idx * chunkSize).toInt()
                            val end = minOf(updatedHtml.size, start + chunkSize)
                            mac.sendBlobToPhone(
                                AssetChunk.serializer(),
                                AssetChunk(
                                    assetId = ag.assetId,
                                    index = idx,
                                    total = total,
                                    size = updatedHtml.size.toLong(),
                                    sha256 = if (idx == 0L) Bytes.sha256Hex(updatedHtml) else null,
                                ),
                                updatedHtml.copyOfRange(start, end),
                            )
                        }
                    }
                }
            }
            val htmlAsset = AssetRef(changedHtmlId, "changed.html", updatedHtml.size.toLong(), "text/html", isImage = false)
            val downloaded = engine.downloadForViewing(mac.macId, htmlAsset)
            assertArrayEquals(updatedHtml, downloaded.file.readBytes())

            // 3. Re-pairing an already paired Mac with new keys preserves user alias and completes on downTopic!
            engine.renameMac(mac.macId, "My Desk Studio")
            assertEquals("My Desk Studio", engine.state.value.macs.first().name)
            val oldKeyHex = Bytes.hex(vault.pairing(mac.macId)!!.m2p)
            val freshCode = mac.rotatePairingTicket()
            engine.startPairing(freshCode.encode())
            awaitUntil {
                val cur = vault.pairing(mac.macId)
                cur != null && Bytes.hex(cur.m2p) != oldKeyHex &&
                    engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE
            }
            assertEquals("My Desk Studio", engine.state.value.macs.first().name)

            engine.close()
            mac.close()
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun helloSendsAndroidPlatformAndLiveSyncsDeviceNameAndIconToConnectedMacs() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempRoot = Files.createTempDirectory("askhuman-engine-identity-sync").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
            val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
            mac.start(scope)

            val receivedHellos = CopyOnWriteArrayList<Hello>()
            mac.onMessage = { plain, _ ->
                if (plain.t == Hello.TYPE) {
                    receivedHellos.add(plain.body(Hello.serializer(), Hello.TYPE))
                }
            }

            val vault = Vault(InMemorySecretStore())
            val localStore = LocalStore(tempRoot)
            val engine = PhoneEngine(
                vault = vault,
                localStore = localStore,
                brokerClient = broker.makeClient(),
                scope = scope,
                clock = clock,
                initialConfig = EngineConfig(
                    deviceName = "Pixel 9",
                    deviceIcon = "android",
                    appVersion = "1.0.0",
                    allowPlainLoopback = true,
                    settleDelayMs = 50L,
                    replyTimeoutMs = 3_000L,
                ),
            )
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            awaitUntil {
                engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE &&
                    receivedHellos.size >= 1
            }

            val initialHello = receivedHellos.first()
            assertEquals("android", initialHello.platform)
            assertEquals("Pixel 9", initialHello.deviceName)
            assertEquals("android", initialHello.deviceIcon)

            // Updating device name immediately pushes a fresh Hello to the connected Mac.
            engine.setDeviceName("Work Pixel")
            awaitUntil {
                receivedHellos.size >= 2 &&
                    engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE
            }
            val renamedHello = receivedHellos.last()
            assertEquals("android", renamedHello.platform)
            assertEquals("Work Pixel", renamedHello.deviceName)
            assertEquals("android", renamedHello.deviceIcon)

            // Updating device icon immediately pushes a fresh Hello to the connected Mac.
            engine.setDeviceIcon("android-tablet")
            awaitUntil {
                receivedHellos.size >= 3 &&
                    engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE
            }
            val reiconedHello = receivedHellos.last()
            assertEquals("android", reiconedHello.platform)
            assertEquals("Work Pixel", reiconedHello.deviceName)
            assertEquals("android-tablet", reiconedHello.deviceIcon)

            // No-op updates must not trigger redundant Hello packets.
            val countBeforeNoOp = receivedHellos.size
            engine.setDeviceName("Work Pixel")
            engine.setDeviceIcon("android-tablet")
            delay(80L)
            assertEquals(countBeforeNoOp, receivedHellos.size)

            assertTrue("Wire contract violations: ${mac.wireViolations}", mac.wireViolations.isEmpty())
            engine.close()
            mac.close()
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun strictWireContractRejectsInvalidVerbsAndValidatesAllClientToMacMessages() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempRoot = Files.createTempDirectory("askhuman-engine-wire-contract").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val broker = LoopbackBroker(mapOf("acct1" to "pw1"))
            val mac = FakeMacHarness(broker, "acct1", "pw1", clock)
            mac.start(scope)

            val vault = Vault(InMemorySecretStore())
            val localStore = LocalStore(tempRoot)
            val engine = PhoneEngine(
                vault = vault,
                localStore = localStore,
                brokerClient = broker.makeClient(),
                scope = scope,
                clock = clock,
                initialConfig = EngineConfig(
                    deviceName = "Pixel 9",
                    deviceIcon = "android",
                    appVersion = "1.0.0",
                    allowPlainLoopback = true,
                    settleDelayMs = 50L,
                    replyTimeoutMs = 3_000L,
                ),
            )
            engine.start()
            engine.setUiForeground(true)
            engine.startPairing(mac.pairCode().encode())
            awaitUntil { engine.state.value.macs.firstOrNull { it.id == mac.macId }?.link == MacLink.ONLINE }

            fun makeAsk(id: String) = RequestView(
                id = id,
                sequence = 1L,
                kind = "ask",
                createdAt = clock.nowMs(),
                agent = AgentRef("claude", "Claude Code"),
                project = ProjectRef("p1", "AskHuman"),
                agentKey = "claude:s1",
                source = "mcp",
                contentHash = "hash-$id",
                ask = AskView(
                    isMarkdown = true,
                    message = MessageView("Proceed?", emptyList()),
                    questions = listOf(QuestionView("Choice", listOf(OptionView("Yes", recommended = true)))),
                    selectOnly = false,
                    single = true,
                ),
            )

            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 2L, request = makeAsk("req-send"), full = true))
            mac.sendToPhone(RequestNew.serializer(), RequestNew(rev = 3L, request = makeAsk("req-cancel"), full = true))
            awaitUntil { engine.state.value.inbox.size == 2 }

            val observedSessionSettings = CopyOnWriteArrayList<String>()
            val observedSessionNotes = CopyOnWriteArrayList<String?>()
            val plainHtmlBytes = ByteArray(205_000) { 0x41 }
            val nonHtmlMimeAssetId = Bytes.newId()

            mac.onMessage = { plain, _ ->
                when (plain.t) {
                    AnswerSubmit.TYPE -> {
                        val sub = plain.body(AnswerSubmit.serializer(), AnswerSubmit.TYPE)
                        mac.sendToPhone(AnswerAck.serializer(), AnswerAck(sub.clientMsgId, sub.requestId, "accepted"))
                    }
                    TodoOperation.TYPE -> {
                        val op = plain.body(TodoOperation.serializer(), TodoOperation.TYPE)
                        mac.sendToPhone(TodoAck.serializer(), TodoAck(op.clientMsgId, "ok", todoId = op.todoId ?: "t-new"))
                    }
                    TaskCreate.TYPE -> {
                        val tc = plain.body(TaskCreate.serializer(), TaskCreate.TYPE)
                        mac.sendToPhone(TaskStatus.serializer(), TaskStatus(tc.clientMsgId, "watching", agentKey = "${tc.agentKind}:s-new"))
                    }
                    AwaySessionSet.TYPE -> {
                        val set = plain.body(AwaySessionSet.serializer(), AwaySessionSet.TYPE)
                        observedSessionSettings.add(set.setting)
                        observedSessionNotes.add(set.note)
                    }
                    AssetGet.TYPE -> {
                        val ag = plain.body(AssetGet.serializer(), AssetGet.TYPE)
                        val chunkSize = Wire.ASSET_CHUNK_BYTES
                        val total = ((plainHtmlBytes.size + chunkSize - 1) / chunkSize).toLong()
                        for (idx in ag.from until minOf(total, ag.from + ag.count)) {
                            val start = (idx * chunkSize).toInt()
                            val end = minOf(plainHtmlBytes.size, start + chunkSize)
                            mac.sendBlobToPhone(
                                AssetChunk.serializer(),
                                AssetChunk(
                                    assetId = ag.assetId,
                                    index = idx,
                                    total = total,
                                    size = plainHtmlBytes.size.toLong(),
                                    sha256 = if (idx == 0L) Bytes.sha256Hex(plainHtmlBytes) else null,
                                ),
                                plainHtmlBytes.copyOfRange(start, end),
                            )
                        }
                    }
                }
            }

            // 1. AnswerSubmit: reject invalid action ("submit") and invalid directive before touching the wire.
            val badActionErr = runCatching {
                engine.submitAnswer(mac.macId, "req-send", "submit", listOf(AnswerItem(0, listOf(0))))
            }.exceptionOrNull()
            assertTrue("Expected BackendException.Invalid for action='submit'", badActionErr is BackendException.Invalid)
            assertEquals("unknown action", badActionErr?.message)

            val badDirErr = runCatching {
                engine.submitAnswer(
                    mac.macId,
                    "req-send",
                    AnswerSubmit.ACTION_SEND,
                    listOf(AnswerItem(0, listOf(0))),
                    directive = AnswerDirective(kind = "snooze", scope = "global"),
                )
            }.exceptionOrNull()
            assertTrue("Expected BackendException.Invalid for unknown directive", badDirErr is BackendException.Invalid)

            // Valid "send" with Away directive + valid "cancel" succeed cleanly.
            engine.submitAnswer(
                mac.macId,
                "req-send",
                AnswerSubmit.ACTION_SEND,
                listOf(AnswerItem(0, listOf(0))),
                directive = AnswerDirectiveChoice(AnswerDirectiveChoice.Kind.AWAY, sessionOnly = true, note = "  " + "x".repeat(600)).wire,
            )
            engine.submitAnswer(mac.macId, "req-cancel", AnswerSubmit.ACTION_CANCEL, emptyList())
            awaitUntil { engine.state.value.inbox.isEmpty() }

            // 2. TodoOperation: reject invalid op ("done"), accept all 9 canonical Rust ops.
            val badTodoErr = runCatching {
                engine.todoApply(mac.macId, TodoOperation(Bytes.newMsgId(), "proj1", op = "done", todoId = "t1"))
            }.exceptionOrNull()
            assertTrue("Expected BackendException.Invalid for op='done'", badTodoErr is BackendException.Invalid)

            val validTodoOps = listOf(
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_ADD, text = "Add item"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_EDIT, todoId = "t1", text = "Edit item"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_COMPLETE, todoId = "t1"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_RESTORE, todoId = "t1"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_REMOVE, todoId = "t1"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_REORDER, order = listOf("t1", "t2")),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_NOTE, todoId = "t1", text = "Note body"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_RELEASE, todoId = "t1"),
                TodoOperation(Bytes.newMsgId(), "proj1", TodoOperation.OP_REMIND, todoId = "t1", on = true),
            )
            for (op in validTodoOps) {
                assertEquals("ok", engine.todoApply(mac.macId, op).status)
            }

            // 3. TaskCreate: reject "ask"/"auto"/"agentDefault" permissions and wrong-agent speed/allowMax; accept valid combinations.
            for (badPerm in listOf("ask", "auto", "agentDefault")) {
                val err = runCatching {
                    engine.createTask(
                        mac.macId,
                        TaskDraft("w1", "SampleApp", "claude", "Claude Code", permission = badPerm, text = "Run"),
                    )
                }.exceptionOrNull()
                assertTrue("Expected invalid permission '$badPerm' to fail", err is BackendException.Invalid)
            }
            assertTrue(
                runCatching {
                    engine.createTask(
                        mac.macId,
                        TaskDraft("w1", "SampleApp", "claude", "Claude Code", permission = TaskCreate.PERMISSION_DEFAULT, speed = TaskSpeed.FAST, text = "Run"),
                    )
                }.exceptionOrNull() is BackendException.Invalid,
            )
            assertTrue(
                runCatching {
                    engine.createTask(
                        mac.macId,
                        TaskDraft("w1", "SampleApp", "codex", "Codex", permission = TaskCreate.PERMISSION_DEFAULT, allowMax = true, text = "Run"),
                    )
                }.exceptionOrNull() is BackendException.Invalid,
            )

            val codexTask = engine.createTask(
                mac.macId,
                TaskDraft("w1", "SampleApp", "codex", "Codex", permission = TaskCreate.PERMISSION_YOLO, speed = TaskSpeed.FAST, text = "Fast run"),
            )
            val cursorTask = engine.createTask(
                mac.macId,
                TaskDraft("w1", "SampleApp", "cursor", "Cursor", permission = TaskCreate.PERMISSION_DEFAULT, allowMax = true, text = "Max run"),
            )
            awaitUntil {
                engine.state.value.tasks.firstOrNull { it.id == codexTask }?.stage == "watching" &&
                    engine.state.value.tasks.firstOrNull { it.id == cursorTask }?.stage == "watching"
            }

            // 4. AwaySessionSet: all 4 settings + 500-char AwayNote cap.
            val overlongNote = "  " + "a".repeat(650) + "  "
            for (setting in AwaySessionSetting.entries) {
                engine.setSessionAway(mac.macId, "s1", setting, note = overlongNote)
            }
            awaitUntil { observedSessionSettings.size == 4 }
            assertEquals(listOf("follow", "away", "mute", "normal"), observedSessionSettings.toList())
            assertTrue(observedSessionNotes.all { it != null && it.length == AwayNote.MAX_CHARS })

            // 5. HTML block dedup only fires when asset.mime == "text/html" (never on text/plain named .html).
            mac.receivedTypes.clear()
            val textNamedHtml = AssetRef(
                assetId = nonHtmlMimeAssetId,
                name = "source.html",
                size = plainHtmlBytes.size.toLong(),
                mime = "text/plain",
                isImage = false,
                sha256 = Bytes.sha256Hex(plainHtmlBytes),
            )
            val fetched = engine.downloadForViewing(mac.macId, textNamedHtml)
            assertArrayEquals(plainHtmlBytes, fetched.file.readBytes())
            assertFalse("Non-text/html MIME must never send asset.html.get", HtmlGet.TYPE in mac.receivedTypes)
            assertTrue(AssetGet.TYPE in mac.receivedTypes)

            assertTrue("Wire contract violations: ${mac.wireViolations}", mac.wireViolations.isEmpty())

            engine.close()
            mac.close()
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }
}
