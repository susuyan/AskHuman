package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.Bytes
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class MessageFixtureTest {
    @Test
    fun editableRecallRoundTripsWithoutChangingLegacyQueries() {
        val query = InterjectQuery("agent", clientMsgId = "id", editable = true, take = true)
        val state = InterjectState("agent", 1, "text", "id", editable = 0, revision = 4, recalled = 2)
        assertEquals("""{"agentKey":"agent"}""", AhJson.encodeToString(InterjectQuery.serializer(), InterjectQuery("agent")))
        val body = AhJsonTree(InterjectQuery.serializer(), query)
        assertEquals(AhJson.parseToJsonElement("""{"clientMsgId":"id","agentKey":"agent","editable":true,"take":true}"""), body)
        assertEquals(state, AhJsonDecode(InterjectState.serializer(), AhJsonTree(InterjectState.serializer(), state)))
    }

    private fun loadMessagesFixture(): JsonObject {
        val fixturesDir = System.getProperty("askhuman.fixtures.dir")
            ?: File("../ios/Fixtures").canonicalPath
        val file = File(fixturesDir, "wire-v1/messages.json")
        assertTrue("Missing fixture ${file.absolutePath}", file.exists())
        return AhJson.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    @Test
    fun everyCatalogSampleRoundTripsToExactJsonAndCoversAllTypes() {
        val fx = loadMessagesFixture()
        val samples = fx["samples"]!!.jsonArray
        assertTrue("Expected at least 60 samples, got ${samples.size}", samples.size >= 60)

        val seen = linkedSetOf<String>()
        for (el in samples) {
            val sample = el.jsonObject
            val type = sample["type"]!!.jsonPrimitive.content
            val label = sample["name"]?.jsonPrimitive?.content?.let { "$type#$it" } ?: type
            val body = sample["body"]!!
            seen.add(type)

            val result = MessageRegistry.normalize(type, body)
            if (result == null) {
                fail("Unknown message type '$type' in fixture")
                continue
            }
            val normalized = result.getOrElse { err ->
                fail("Failed to round-trip $label: ${err.message}\n$err")
                return
            }
            assertEquals("Round-trip mismatch for $label", body, normalized)
        }

        assertEquals(104, MessageRegistry.allTypes.size)
        assertEquals(105, MessageRegistry.allTypesIncludingTraffic.size)
        assertEquals(MessageRegistry.allTypes, seen)
    }

    @Test
    fun muteSamplesDecodeAndLegacyPeersOmitMuteFields() {
        val samples = loadMessagesFixture()["samples"]!!.jsonArray.map { it.jsonObject }
        fun body(type: String, name: String) = samples.single {
            it["type"]?.jsonPrimitive?.content == type && it["name"]?.jsonPrimitive?.content == name
        }.getValue("body")

        val caps = AhJsonDecode(HelloAck.serializer(), body(HelloAck.TYPE, "agent-mute")).caps
        assertTrue(caps.agentMute)
        assertNull(AhJsonTree(Caps.serializer(), caps.copy(agentMute = false)).jsonObject["agentMute"])
        val legacy = AhJsonDecode(AwayState.serializer(), body(AwayState.TYPE, "off"))
        assertNull(legacy.muteAll)
        assertNull(legacy.mutedAgents)
        assertNull(legacy.configuredAgents)
        val state = AhJsonDecode(AwayState.serializer(), body(AwayState.TYPE, "muted"))
        assertEquals(true, state.muteAll)
        assertEquals(listOf("codex"), state.mutedAgents)
        assertEquals(listOf("codex", "antigravity"), state.configuredAgents)
        assertEquals(AwaySet("a8", on = false, muteAll = true), AhJsonDecode(AwaySet.serializer(), body(AwaySet.TYPE, "mute-on")))
        assertEquals(
            AwaySet("a9", on = false, muteAll = false, allAgents = true),
            AhJsonDecode(AwaySet.serializer(), body(AwaySet.TYPE, "mute-off")),
        )
        assertEquals(AwayAgentSet("a6", "codex", false), AhJsonDecode(AwayAgentSet.serializer(), body(AwayAgentSet.TYPE, "unmute")))
        assertEquals(
            AwayMuteAck("a6", false, "blockedByPending", 2, listOf("codex"), "req-1"),
            AhJsonDecode(AwayMuteAck.serializer(), body(AwayMuteAck.TYPE, "blocked")),
        )
        val invalid = AwayMuteAck("a10", false, "invalidAgent")
        assertEquals(invalid, AhJsonDecode(AwayMuteAck.serializer(), AhJsonTree(AwayMuteAck.serializer(), invalid)))
    }

    @Test
    fun trafficUsageSamplesRoundTrip() {
        val fx = loadMessagesFixture()
        val samples = fx["trafficUsageSamples"]!!.jsonArray
        assertTrue(samples.size >= 3)

        val names = mutableSetOf<String>()
        for (el in samples) {
            val sample = el.jsonObject
            val name = sample["name"]!!.jsonPrimitive.content
            assertEquals(name, TrafficSync.TYPE, sample["type"]!!.jsonPrimitive.content)
            val body = sample["body"]!!
            val sync = AhJson.decodeFromJsonElement(TrafficSync.serializer(), body)
            val encoded = AhJson.encodeToJsonElement(TrafficSync.serializer(), sync)
            assertEquals(name, body, encoded)
            when (name) {
                "update" -> assertTrue(name, !sync.want && sync.records.isNotEmpty())
                "update-that-asks" -> assertTrue(name, sync.want && sync.records.isNotEmpty())
                "request" -> assertTrue(name, sync.want && sync.records.isEmpty())
                else -> fail("Unexpected trafficUsage sample '$name'")
            }
            names.add(name)
        }
        assertEquals(samples.size, names.size)

        // Verify want omission when false.
        assertEquals(
            AhJson.parseToJsonElement("""{"records":[]}"""),
            AhJson.encodeToJsonElement(TrafficSync.serializer(), TrafficSync(records = emptyList())),
        )
        assertEquals(
            AhJson.parseToJsonElement("""{"records":[],"want":true}"""),
            AhJson.encodeToJsonElement(TrafficSync.serializer(), TrafficSync(records = emptyList(), want = true)),
        )
    }

    @Test
    fun unknownTypesAndBadShapesAreRejected() {
        assertNull(MessageRegistry.normalize("nope", buildJsonObject {}))
        val bad = MessageRegistry.normalize(
            AnswerAck.TYPE,
            buildJsonObject { put("status", "accepted") },
        )
        assertNotNull(bad)
        assertTrue(bad!!.isFailure)
    }

    @Test
    fun agentOptionModelsDecodesLossily() {
        val raw = """
            {
              "kind": "codex",
              "label": "Codex",
              "ready": true,
              "subtitle": "codex",
              "permissionSelectable": true,
              "models": [
                {"id": "good-1", "label": "Good 1"},
                {"bad": "missing id and label"},
                {"id": "good-2", "label": "Good 2", "fastSupported": false}
              ]
            }
        """.trimIndent()
        val option = AhJson.decodeFromString(AgentOption.serializer(), raw)
        assertEquals(2, option.models?.size)
        assertEquals("good-1", option.models?.get(0)?.id)
        assertEquals("good-2", option.models?.get(1)?.id)
        assertEquals(false, option.models?.get(1)?.fastSupported)
    }

    @Test
    fun htmlAnnotationsAndAttachmentAnnotationGroupsRoundTrip() {
        val group = AttachmentAnnotationGroup.Html(
            target = AttachmentAnnotationTarget.InlineHtml(blockIndex = 0, label = "Chart"),
            viewport = HtmlViewport(width = 390, height = 844),
            entries = listOf(
                HtmlAnnotationEntry(
                    number = 1,
                    payload = HtmlAnnotationKind.Element(
                        label = "Submit button",
                        selector = "button.primary",
                        htmlSnippet = "<button class=\"primary\">Go</button>",
                        bbox = HtmlRect(10, 20, 100, 44),
                    ),
                    note = "Make wider",
                ),
                HtmlAnnotationEntry(
                    number = 2,
                    payload = HtmlAnnotationKind.Area(
                        bbox = HtmlRect(0, 0, 200, 120),
                        container = "section.hero",
                        elements = listOf(HtmlAreaElement("Title", "h1")),
                        totalElements = 3,
                    ),
                ),
                HtmlAnnotationEntry(
                    number = 3,
                    payload = HtmlAnnotationKind.Text(
                        quote = "Hello world",
                        prefix = "Say ",
                        suffix = "!",
                        label = "Paragraph",
                        selector = "p:nth-of-type(1)",
                        bbox = HtmlRect(12, 50, 90, 18),
                    ),
                    note = "Fix typo",
                ),
            ),
        )
        val encoded = AhJson.encodeToJsonElement(AttachmentAnnotationGroup.serializer(), group)
        val decoded = AhJson.decodeFromJsonElement(AttachmentAnnotationGroup.serializer(), encoded)
        assertEquals(group, decoded)
        assertEquals(3, decoded.itemCount)
    }

    @Test
    fun pairCodeTopicsAndPresenceParity() {
        val code = PairCode(
            v = 1,
            h = "broker.example",
            p = 8883,
            w = 8084,
            u = "user1",
            pw = "pw",
            r = "https://relay.example",
            m = "m".repeat(26),
            mn = "Home Mac",
            t = "t".repeat(26),
            ts = Bytes.b64u(ByteArray(32) { 1 }),
            ek = Bytes.b64u(ByteArray(32) { 2 }),
            x = 1_800_000_000L,
        )
        val encoded = code.encode()
        assertTrue(encoded.startsWith(PairCode.PREFIX))
        assertEquals(code, PairCode.decode(encoded))
        assertEquals(code, PairCode.decode("  $encoded\n"))
        assertNull(PairCode.decode("ahpair1.@@@"))
        assertNull(PairCode.decode("other"))

        assertEquals("ah/u1/d/p", Wire.topicDown("u1", "p"))
        assertEquals("ah/u1/u/m", Wire.topicUp("u1", "m"))
        assertEquals("ah/u1/s/+", Wire.topicPresenceFilter("u1"))
        assertEquals("x", Wire.presenceDevice("u1", "ah/u1/s/x"))
        assertNull(Wire.presenceDevice("u1", "ah/u2/s/x"))
        assertNull(Wire.presenceDevice("u1", "ah/u1/s/x/y"))
        for (bad in listOf("", "+", "#", "+/#", "a/b", "a b", "\u540d\u5b57")) {
            assertFalse(bad, Wire.isValidBrokerUser(bad))
        }
        assertTrue(Wire.isValidBrokerUser("askhuman01"))

        val oldPresence = AhJson.decodeFromString(Presence.serializer(), """{"o":1,"t":5,"r":"mac","e":"abc"}""")
        assertEquals(Presence(o = 1, t = 5, r = "mac", fg = 0, e = "abc", u = null), oldPresence)
        val updatingPresence = Presence(o = 0, t = 5, r = "mac", fg = 0, e = "abc", u = "updating")
        val tree = AhJson.encodeToJsonElement(Presence.serializer(), updatingPresence).jsonObject
        assertEquals(JsonPrimitive("updating"), tree["u"])
    }

    @Test
    fun pushPlainHeaderLinesMatchPushHeaderTests() {
        fun plain(
            agent: String = "Claude Code",
            project: String = "relay",
            mac: String = "Home Mac",
            session: String? = null,
        ) = PushPlain(
            k = "ask",
            rid = "r1",
            mac = mac,
            agent = agent,
            project = project,
            session = session,
            text = "Pick a database",
            ts = 1,
        )

        assertEquals(PushPlain.HeaderLines("Claude Code · relay", "Home Mac"), plain().headerLines)
        assertEquals(
            PushPlain.HeaderLines("Fix the flaky login test", "Claude Code · relay · Home Mac"),
            plain(session = "Fix the flaky login test").headerLines,
        )
        assertEquals(PushPlain.HeaderLines("Claude Code · relay", "Home Mac"), plain(session = "  \n ").headerLines)
        assertEquals(PushPlain.HeaderLines("Fix it", "Claude Code · Home Mac"), plain(project = "", session = "Fix it").headerLines)
        assertEquals(PushPlain.HeaderLines("Home Mac", ""), plain(agent = "", project = "").headerLines)
        assertEquals(PushPlain.HeaderLines("Fix it", "Home Mac"), plain(agent = "", project = "", session = "Fix it").headerLines)

        // Absent session field is omitted on the wire.
        val omitted = AhJson.encodeToJsonElement(PushPlain.serializer(), plain()).jsonObject
        assertNull(omitted["session"])
        val withSession = AhJson.encodeToJsonElement(PushPlain.serializer(), plain(session = "Fix it")).jsonObject
        assertEquals("Fix it", withSession["session"]?.jsonPrimitive?.content)
    }

    @Test
    fun sessionTitleCleanAndUnknownDeliveryPreservation() {
        val cleaned = SessionTitleChange.clean(
            listOf(
                SessionTitleChange(t = 200, title = "  Second   line\n", src = "agent"),
                SessionTitleChange(t = 100, title = "First", src = "backfill"),
                SessionTitleChange(t = 250, title = "Second line", src = "manual"),
                SessionTitleChange(t = 300, title = "   ", src = "auto"),
                SessionTitleChange(t = 400, title = "a".repeat(130), src = "manual"),
            ),
        )
        assertEquals(3, cleaned.size)
        assertEquals("First", cleaned[0].title)
        assertEquals("Second line", cleaned[1].title)
        assertEquals("a".repeat(120) + "…", cleaned[2].title)

        val unknownReply = AhJson.decodeFromString(
            SessionNoteReply.serializer(),
            """{"delivery":"future_mode","text":"ok"}""",
        )
        assertEquals(SessionNoteReplyDelivery.Unknown("future_mode"), unknownReply.delivery)
        assertEquals(
            """{"delivery":"future_mode","text":"ok"}""",
            AhJson.encodeToString(SessionNoteReply.serializer(), unknownReply),
        )
    }

    @Test
    fun assetPreviewAndSessionMarksOmissionAndBackwardCompat() {
        val oldCaps = AhJson.decodeFromString(Caps.serializer(), """{"newTask":true,"interject":true,"watch":true,"binary":true}""")
        assertFalse(oldCaps.assetPreview)
        assertFalse(oldCaps.sessionMarks)
        assertFalse(oldCaps.agentMute)
        assertNull(AhJson.encodeToJsonElement(Caps.serializer(), oldCaps).jsonObject["assetPreview"])
        assertNull(AhJson.encodeToJsonElement(Caps.serializer(), oldCaps).jsonObject["sessionMarks"])

        val head = Plain.blobHeader(
            AssetChunk.serializer(),
            AssetChunk(assetId = "a1", index = 1, total = 1, size = 3, variant = "preview", data = ""),
            nowMs = 5,
        )
        assertEquals("preview", head.b.jsonObject["variant"]?.jsonPrimitive?.content)
        assertNull(head.b.jsonObject["data"])

        val mark = MarkView(glyph = "F", color = "blue")
        assertEquals(AhJson.parseToJsonElement("""{"glyph":"F","color":"blue"}"""), AhJson.encodeToJsonElement(MarkView.serializer(), mark))
        assertEquals(mark, AhJson.decodeFromString(MarkView.serializer(), """{"glyph":"F","color":"blue"}"""))

        try {
            AhJson.decodeFromString(SessionEdit.serializer(), """{"clientMsgId":"m","agentKey":"a:b","op":"explode"}""")
            fail("Unknown SessionEditOp must fail decoding")
        } catch (_: Exception) {
            // Expected.
        }

        // Legacy TrafficRecord without deviceKind defaults kind to "mac" while omitting deviceKind on re-encode.
        val legacyTraffic = AhJson.decodeFromString(
            TrafficRecord.serializer(),
            """{"broker":"b","month":"2026-11","macId":"m1","bytesIn":1,"bytesOut":2,"msgsIn":3,"msgsOut":4,"updatedAt":5}""",
        )
        assertNull(legacyTraffic.deviceKind)
        assertEquals("mac", legacyTraffic.kind)
        assertEquals("b|2026-11|mac|m1", legacyTraffic.key)
    }
}
