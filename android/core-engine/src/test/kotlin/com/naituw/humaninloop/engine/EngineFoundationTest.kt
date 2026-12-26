package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.crypto.RawDeflate
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.CanInterject
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.HtmlChunk
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.PairAccept
import com.naituw.humaninloop.protocol.PairCode
import com.naituw.humaninloop.protocol.PairPending
import com.naituw.humaninloop.protocol.PairReject
import com.naituw.humaninloop.protocol.Ping
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.RequestFull
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.UploadChunk
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WireFormat
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EngineFoundationTest {
    private fun fixturesDir(): File =
        File(System.getProperty("askhuman.fixtures.dir") ?: File("../ios/Fixtures").canonicalPath)

    @Serializable
    private data class ArrivalSample(
        val elapsed: Double,
        val origin: ArrivalMotion.Point,
        val target: ArrivalMotion.Point,
        val frame: ArrivalMotion.Frame,
    )

    @Test
    fun arrivalMotionMatchesFixtureExactly() {
        val file = File(fixturesDir(), "arrival-motion.json")
        assertTrue("Missing ${file.absolutePath}", file.exists())
        val samples = AhJson.decodeFromString(ListSerializer(ArrivalSample.serializer()), file.readText())
        assertTrue(samples.size >= 30)
        for (sample in samples) {
            val actual = ArrivalMotion.frame(sample.elapsed, sample.origin, sample.target)
            val expected = sample.frame
            val eps = 1e-9
            assertEquals("x at ${sample.elapsed}", expected.x, actual.x, eps)
            assertEquals("y at ${sample.elapsed}", expected.y, actual.y, eps)
            assertEquals("scale at ${sample.elapsed}", expected.scale, actual.scale, eps)
            assertEquals("stretchX at ${sample.elapsed}", expected.stretchX, actual.stretchX, eps)
            assertEquals("stretchY at ${sample.elapsed}", expected.stretchY, actual.stretchY, eps)
            assertEquals("opacity at ${sample.elapsed}", expected.opacity, actual.opacity, eps)
            assertEquals("angle at ${sample.elapsed}", expected.angle, actual.angle, eps)
            assertEquals("morph at ${sample.elapsed}", expected.morph, actual.morph, eps)
            assertEquals("plateOpacity at ${sample.elapsed}", expected.plateOpacity, actual.plateOpacity, eps)
            assertEquals("haloOpacity at ${sample.elapsed}", expected.haloOpacity, actual.haloOpacity, eps)
            assertEquals("done at ${sample.elapsed}", expected.done, actual.done)
        }
    }

    @Test
    fun replayTableEnforcesClockSkewDedupAndFailClosedCap() {
        val table = ReplayTable(maxCount = 3, windowMs = 60_000L, clockSkewMs = 5_000L)
        val now = 1_792_900_000_000L

        assertEquals(ReplayTable.Result.CLOCK_SKEW, table.checkAndInsert("m0", now - 5_001L, now))
        assertEquals(ReplayTable.Result.CLOCK_SKEW, table.checkAndInsert("m0", now + 5_001L, now))
        assertEquals(ReplayTable.Result.INVALID_ID, table.checkAndInsert("", now, now))
        assertEquals(ReplayTable.Result.INVALID_ID, table.checkAndInsert("a".repeat(65), now, now))

        assertEquals(ReplayTable.Result.ACCEPTED, table.checkAndInsert("m1", now, now))
        assertEquals(ReplayTable.Result.DUPLICATE, table.checkAndInsert("m1", now, now))
        assertEquals(ReplayTable.Result.ACCEPTED, table.checkAndInsert("m2", now, now))
        assertEquals(ReplayTable.Result.ACCEPTED, table.checkAndInsert("m3", now, now))
        // Fail closed when full with unexpired ids.
        assertEquals(ReplayTable.Result.TABLE_FULL, table.checkAndInsert("m4", now, now))
        // After TTL passes, old ids prune and new id is accepted.
        assertEquals(ReplayTable.Result.ACCEPTED, table.checkAndInsert("m4", now + 61_000L, now + 61_000L))
    }

    @Test
    fun wireCodecNegotiatesBinaryAndBlobFramesAndNeverUsesBinaryForHello() {
        val key = ByteArray(32) { 42 }
        val phoneId = Bytes.newId()
        val macId = Bytes.newId()
        val topic = Wire.topicUp("user1", macId)
        val scope = EnvelopeScope.Topic(topic)

        val helloWire = WireCodec.sealMessage(
            Hello.serializer(),
            Hello(nonce = "n1", appVer = "1.0", deviceName = "Pixel"),
            nowMs = 1000L,
            key = key,
            scope = scope,
            sender = phoneId,
            kid = Wire.KID_PAIR,
            peerSupportsBinary = true,
        )
        assertEquals('{'.code.toByte(), helloWire[0])

        val pingWire = WireCodec.sealMessage(
            Ping.serializer(),
            Ping(t = 123L),
            nowMs = 1000L,
            key = key,
            scope = scope,
            sender = phoneId,
            kid = Wire.KID_PAIR,
            peerSupportsBinary = true,
        )
        assertEquals(AhEnvelope.BINARY_MAGIC, pingWire[0])
        val openedPing = WireCodec.openMessage(WireCodec.parseFrame(pingWire), key, scope) as OpenedMessage.Message
        assertEquals(123L, openedPing.plain.body(Ping.serializer(), Ping.TYPE).t)

        val chunkData = byteArrayOf(1, 2, 3, 4, 5)
        val blobWire = WireCodec.sealUploadChunk(
            uploadId = Bytes.newId(),
            index = 0L,
            rawBytes = chunkData,
            nowMs = 1000L,
            key = key,
            scope = scope,
            sender = phoneId,
            peerSupportsBinary = true,
        )
        assertEquals(AhEnvelope.BINARY_MAGIC, blobWire[0])
        val openedBlob = WireCodec.openMessage(WireCodec.parseFrame(blobWire), key, scope) as OpenedMessage.Blob
        assertArrayEquals(chunkData, openedBlob.bytes)
        assertEquals(0L, openedBlob.head.body(UploadChunk.serializer(), UploadChunk.TYPE).index)
    }

    @Test
    fun pairingSessionFullHandshakeAndRejectAndExpiry() {
        val nowMs = 1_792_900_000_000L
        val macId = Bytes.newId()
        val phoneId = Bytes.newId()
        val ticketId = Bytes.newId()
        val ticketSecret = Bytes.random(32)
        val macKeyPair = AhCrypto.KeyPair()

        val code = PairCode(
            v = 1,
            h = "broker.example",
            p = 8883,
            w = 8084,
            u = "acct1",
            pw = "secret",
            r = Wire.DEFAULT_RELAY_URL,
            m = macId,
            mn = "Studio Mac",
            t = ticketId,
            ts = Bytes.b64u(ticketSecret),
            ek = Bytes.b64u(macKeyPair.publicKey),
            x = (nowMs / 1000L) + 300L,
        )

        val started = PairingSession.start(
            rawCode = code.encode(),
            phoneId = phoneId,
            nowMs = nowMs,
            existingBroker = null,
            hasExistingMacs = false,
        )
        assertTrue(started is PairingSession.Companion.StartResult.Ready)
        val session = (started as PairingSession.Companion.StartResult.Ready).session

        // Mac computes identical ticketKey, pairKeys, and SAS from pair.request.
        val reqWire = session.buildPairRequest("Pixel 9", "1.0", nowMs)
        val macTicketKey = AhCrypto.ticketKey(ticketSecret, ticketId)
        val openedReq = AhEnvelope.openMessage(
            macTicketKey,
            EnvelopeScope.Topic(session.pairTopic),
            AhEnvelope.parseFrame(reqWire),
        ) as OpenedMessage.Message
        val reqBody = openedReq.plain.body(com.naituw.humaninloop.protocol.PairRequest.serializer(), com.naituw.humaninloop.protocol.PairRequest.TYPE)
        val macShared = macKeyPair.sharedSecret(Bytes.b64uDecode(reqBody.ek)!!)!!
        val macKeys = AhCrypto.derivePairKeys(
            macShared,
            AhCrypto.PairContext(macId, phoneId, ticketId, ticketSecret, macKeyPair.publicKey, Bytes.b64uDecode(reqBody.ek)!!),
        )
        assertEquals(AhCrypto.sasCode(macKeys.sas), session.sas)

        // Mac sends pair.pending on pairTopic (kid=0, ticketKey) -> MacConfirming.
        val pendingWire = Plain.of(PairPending.serializer(), PairPending(macId), nowMs)
            .sealed(macTicketKey, EnvelopeScope.Topic(session.pairTopic), macId, Wire.KID_TICKET, WireFormat.JSON)
        assertTrue(session.handlePairTopic(pendingWire, nowMs) is PairingSession.InboundOutcome.Pending)
        assertEquals(PairingStage.MacConfirming, session.stage)

        // Mac sends pair.accept on phone's downTopic (kid=1, pairKeys.m2p) -> phone builds pair.done sealed with k_p2m.
        val downTopic = Wire.topicDown("acct1", phoneId)
        val caps = Caps(newTask = true, interject = true, watch = true, todos = true, away = true, binary = true)
        val acceptWire = Plain.of(PairAccept.serializer(), PairAccept(macId, "Studio Mac", "mac-studio", caps), nowMs)
            .sealed(macKeys.m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, WireFormat.JSON)
        // pair.accept must NOT be accepted on pairTopic with ticketKey.
        assertTrue(session.handlePairTopic(acceptWire, nowMs) is PairingSession.InboundOutcome.Ignored)
        val outcome = session.tryHandlePairAccept(downTopic, acceptWire, nowMs, "Pixel 9")!!
        assertEquals(caps, outcome.accept.caps)
        val openedDone = AhEnvelope.openMessage(
            macKeys.p2m,
            EnvelopeScope.Topic(outcome.uplinkTopic),
            AhEnvelope.parseFrame(outcome.pairDonePayload),
        ) as OpenedMessage.Message
        assertEquals("Pixel 9", openedDone.plain.body(com.naituw.humaninloop.protocol.PairDone.serializer(), com.naituw.humaninloop.protocol.PairDone.TYPE).name)

        // Expired QR fails immediately.
        val expiredCode = code.copy(x = (nowMs / 1000L) - 1L).encode()
        val exp = PairingSession.start(expiredCode, phoneId, nowMs, null, false)
        assertTrue(exp is PairingSession.Companion.StartResult.Failed && exp.failure == PairingFailure.Expired)

        // Rejected pairing surfaces reason on pairTopic.
        val started2 = PairingSession.start(code.encode(), phoneId, nowMs, null, false) as PairingSession.Companion.StartResult.Ready
        val rejWire = Plain.of(PairReject.serializer(), PairReject("denied"), nowMs)
            .sealed(macTicketKey, EnvelopeScope.Topic(started2.session.pairTopic), macId, Wire.KID_TICKET, WireFormat.JSON)
        val rej = started2.session.handlePairTopic(rejWire, nowMs) as PairingSession.InboundOutcome.Rejected
        assertEquals("denied", rej.reason)
    }

    @Test
    fun requestPageProjectionMatchesMessagesJsonPageOrderFixture() {
        val file = File(fixturesDir(), "wire-v1/messages.json")
        val fx = AhJson.parseToJsonElement(file.readText()).jsonObject
        val pageOrder = fx["pageOrder"]!!.jsonObject
        val samples = fx["samples"]!!.jsonArray

        val viewsById = linkedMapOf<String, RequestView>()
        for (el in samples) {
            val obj = el.jsonObject
            val name = obj["name"]?.jsonPrimitive?.content ?: continue
            if (!name.startsWith("page-order-")) continue
            val full = AhJson.decodeFromJsonElement(RequestFull.serializer(), obj["body"]!!)
            viewsById[full.request.id] = full.request
        }

        fun toItem(view: RequestView): InboxItem = InboxItem(
            macId = "m1",
            macName = "Mac",
            requestId = view.id,
            summary = RequestSummary(
                id = view.id,
                kind = view.kind,
                project = view.project,
                agent = view.agent,
                createdAt = view.createdAt,
                preview = view.previewLine(),
                contentHash = view.contentHash,
                size = 100,
            ),
            view = view,
            receivedAtMs = view.createdAt,
            unread = true,
            state = RequestState.Pending,
        )

        fun verifyOrder(key: String, ids: List<String>) {
            val expectedGroups = pageOrder[key]!!.jsonArray.map { arr ->
                arr.jsonArray.map { it.jsonPrimitive.content }
            }
            val items = ids.map { toItem(viewsById[it]!!) }
            val projected = projectRequestPages(items)
            val actualGroups = projected.rows.map { row -> row.members.map { it.requestId } }.toSet()
            assertEquals(key, expectedGroups.toSet(), actualGroups)
        }

        val seqIds = listOf("z-first", "question", "a-late", "\u00c5z", "\u212ba")
        verifyOrder("sequence", seqIds)
        verifyOrder("legacy", seqIds + "old-mac")
    }

    @Test
    fun htmlDownloadReusesCachedBlocksAndInflatesMissingRanges() {
        val block0 = ByteArray(4096) { 0x41 }
        val block1 = ByteArray(4096) { 0x42 }
        val block2 = ByteArray(512) { 0x43 }
        val fullHtml = block0 + block1 + block2
        val fullHash = Bytes.sha256Hex(fullHtml)

        fun encodeBlock(data: ByteArray): ByteArray {
            val out = ByteArray(36)
            val sz = data.size
            out[0] = ((sz ushr 24) and 0xFF).toByte()
            out[1] = ((sz ushr 16) and 0xFF).toByte()
            out[2] = ((sz ushr 8) and 0xFF).toByte()
            out[3] = (sz and 0xFF).toByte()
            System.arraycopy(Bytes.sha256(data), 0, out, 4, 32)
            return out
        }
        val manifest = encodeBlock(block0) + encodeBlock(block1) + encodeBlock(block2)

        val cache = object : HtmlBlockLookup {
            override fun reuseBlocks(macId: String, neededDigestsHex: Set<String>): Map<String, ByteArray> {
                val h0 = Bytes.sha256Hex(block0)
                return if (h0 in neededDigestsHex) mapOf(h0 to block0) else emptyMap()
            }
        }

        val dl = HtmlDownload()
        val manifestReq = dl.nextRequest("a1")
        assertTrue(manifestReq.ranges.isEmpty())

        val step1 = dl.receive(
            HtmlChunk(assetId = "a1", ticket = manifestReq.ticket, index = 0, total = 1, deflated = false, sha256 = fullHash),
            manifest,
            "m1",
            cache,
        )
        assertTrue(step1 is HtmlDownload.Step.More)

        // Block 0 was reused; only contiguous range for block1 + block2 is requested.
        val rangeReq = dl.nextRequest("a1")
        assertEquals(1, rangeReq.ranges.size)
        assertEquals(4096, rangeReq.ranges[0].start)
        assertEquals(4096 + 512, rangeReq.ranges[0].size)

        val deflatedMissing = RawDeflate.compress(block1 + block2)
        val step2 = dl.receive(
            HtmlChunk(assetId = "a1", ticket = rangeReq.ticket, index = 0, total = 1, deflated = true),
            deflatedMissing,
            "m1",
            cache,
        )
        assertTrue(step2 is HtmlDownload.Step.Complete)
        assertArrayEquals(fullHtml, (step2 as HtmlDownload.Step.Complete).bytes)
    }

    @Test
    fun watchLeanMergeReadingLeaseAndAgentLineage() {
        val text1 = WatchLatestText("id1", "r1", "thinking", "Checking gateway")
        var ws = WatchState(macId = "m1", agentKey = "claude:s1", receivedAtMs = 1000L)
        ws = ws.mergingFrame(1L, WatchFrameData(phase = "working", latestText = text1), 1000L)
        assertEquals(text1, ws.frame?.latestText)

        // Lean reference frame restores held text.
        ws = ws.mergingFrame(
            2L,
            WatchFrameData(phase = "working", latestReference = WatchLatestReference("thinking", "r1")),
            2000L,
        )
        assertEquals(text1, ws.frame?.latestText)

        // Reading lease: touching holds updates; lifting grants 3s lease; 10s interval otherwise.
        var pres = WatchTextPresentation()
        pres = pres.receive(text1, nowMs = 10_000L)
        assertEquals(text1, pres.displayed)
        val text2 = WatchLatestText("id1", "r2", "assistant", "Done checking")
        pres = pres.touchBegan().receive(text2, nowMs = 25_000L)
        assertEquals(text1, pres.displayed)
        assertTrue(pres.hasNewContent)
        pres = pres.touchEnded(nowMs = 25_000L)
        pres = pres.tick(nowMs = 27_999L)
        assertEquals(text1, pres.displayed)
        pres = pres.tick(nowMs = 28_000L)
        assertEquals(text2, pres.displayed)

        // AgentLineage resolves silent child, detached child, and adopted supervision.
        val proj = ProjectRef("p", "Proj")
        val parent = AgentItem("m1", "Mac", AgentView("codex:p", "codex", "Codex", "p", "Main", proj, "working", 1, 2))
        val silentChild = AgentItem(
            "m1",
            "Mac",
            AgentView("codex:c1", "codex", "Codex", "c1", "Sub", proj, "working", 2, 3, parentSessionId = "p", spawnLabel = "Review", silent = true),
        )
        val detachedChild = AgentItem(
            "m1",
            "Mac",
            AgentView("codex:c2", "codex", "Codex", "c2", "Detached", proj, "idle", 2, 3, parentSessionId = "missing", supervisorSessionId = "p"),
        )
        val info = AgentLineage.resolve(listOf(parent, silentChild, detachedChild)).associateBy { it.agent.agentKey }
        assertTrue(info["codex:c1"]!!.isNestedUnderParent)
        assertEquals(1, info["codex:c1"]!!.spawnDepth)
        assertTrue(info["codex:c2"]!!.isDetachedChild)
        assertTrue(info["codex:c2"]!!.isAdoptedSupervised)
    }

    @Test
    fun pairingSessionAllowsPortChangesOnSameAccountAndRejectsDifferentBroker() {
        val nowMs = 1_792_900_000_000L
        val phoneId = Bytes.newId()
        val macId = Bytes.newId()
        val ticketId = Bytes.newId()
        val ticketSecret = Bytes.random(32)
        val macKeyPair = AhCrypto.KeyPair()

        val existing = com.naituw.humaninloop.transport.BrokerConfig(
            host = "broker.example.net",
            port = 8883,
            wsPort = 8084,
            username = "acct1",
            password = "secret",
            lastTransport = "tls",
        )
        val wssOnlyCode = PairCode(
            v = 1,
            h = "BROKER.EXAMPLE.NET",
            p = 0,
            w = 443,
            u = "acct1",
            pw = "secret",
            r = Wire.DEFAULT_RELAY_URL,
            m = macId,
            mn = "Studio Mac",
            t = ticketId,
            ts = Bytes.b64u(ticketSecret),
            ek = Bytes.b64u(macKeyPair.publicKey),
            x = (nowMs / 1000L) + 300L,
        )

        assertTrue(PairingSession.sameAccount(existing, wssOnlyCode))
        assertTrue(PairingSession.sameAccount(existing, existing.copy(host = "BROKER.EXAMPLE.NET", port = 0, wsPort = 443)))

        val started = PairingSession.start(
            rawCode = wssOnlyCode.encode(),
            phoneId = phoneId,
            nowMs = nowMs,
            existingBroker = existing,
            hasExistingMacs = true,
        )
        assertTrue("same host+username with updated ports must succeed", started is PairingSession.Companion.StartResult.Ready)
        val session = (started as PairingSession.Companion.StartResult.Ready).session
        assertEquals(0, session.brokerConfig.port)
        assertEquals(443, session.brokerConfig.wsPort)
        assertEquals("tls", session.brokerConfig.lastTransport)

        val differentUser = wssOnlyCode.copy(u = "acct2")
        assertFalse(PairingSession.sameAccount(existing, differentUser))
        val rejectedUser = PairingSession.start(
            rawCode = differentUser.encode(),
            phoneId = phoneId,
            nowMs = nowMs,
            existingBroker = existing,
            hasExistingMacs = true,
        )
        assertTrue(rejectedUser is PairingSession.Companion.StartResult.Failed && rejectedUser.failure == PairingFailure.DifferentBroker)

        val differentHost = wssOnlyCode.copy(h = "other.example.net")
        assertFalse(PairingSession.sameAccount(existing, differentHost))
        val rejectedHost = PairingSession.start(
            rawCode = differentHost.encode(),
            phoneId = phoneId,
            nowMs = nowMs,
            existingBroker = existing,
            hasExistingMacs = true,
        )
        assertTrue(rejectedHost is PairingSession.Companion.StartResult.Failed && rejectedHost.failure == PairingFailure.DifferentBroker)
    }
}
