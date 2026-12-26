package com.naituw.humaninloop.app

import com.naituw.humaninloop.app.locale.AppLocaleOption
import com.naituw.humaninloop.app.notifications.DeepLinkTarget
import com.naituw.humaninloop.app.notifications.EnglishNotificationStrings
import com.naituw.humaninloop.app.notifications.NotificationChannels
import com.naituw.humaninloop.app.notifications.NotificationFormatter
import com.naituw.humaninloop.app.notifications.NotificationHint
import com.naituw.humaninloop.protocol.PushPlain
import com.naituw.humaninloop.store.DecryptedPush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationInfrastructureTest {
    private val macId = "aaaaaaaaaaaaaaaaaaaaaaaaaa"

    private fun plain(
        kind: String,
        text: String,
        session: String? = null,
        rid: String? = "req-1",
    ) = PushPlain(
        k = kind,
        rid = rid,
        mac = "Home Mac",
        agent = "Claude Code",
        project = "SampleApp",
        session = session,
        text = text,
        ts = 1_700_000_000_000L,
    )

    @Test
    fun channelRoutingSeparatesAlertsFromSilentNotesAndResolved() {
        for (alertKind in listOf(
            "ask",
            "confirm",
            "follow.done",
            "follow.waiting",
            "follow.failed",
            "follow.incomplete",
            "future.unknown",
        )) {
            assertEquals(
                "expected alerts channel for $alertKind",
                NotificationChannels.CHANNEL_ALERTS,
                NotificationChannels.channelIdForWireKind(alertKind),
            )
            assertFalse(NotificationChannels.isSilent(DecryptedPush.Kind.fromWire(alertKind)))
        }

        for (silentKind in listOf("note", "resolved")) {
            assertEquals(
                "expected silent channel for $silentKind",
                NotificationChannels.CHANNEL_SILENT,
                NotificationChannels.channelIdForWireKind(silentKind),
            )
            assertTrue(NotificationChannels.isSilent(DecryptedPush.Kind.fromWire(silentKind)))
        }
    }

    @Test
    fun notificationHintRoundTripsExtrasMapAndJson() {
        val hint = NotificationHint(
            macId = macId,
            requestId = "req-42",
            kind = "ask",
            agentKey = "claude:s1",
            title = "Auth refactor",
            subtitle = "Claude Code · SampleApp · Home Mac",
            body = "Approve schema change?",
        )

        assertEquals(hint, NotificationHint.fromExtrasMap(hint.toExtrasMap()))
        assertEquals(hint, NotificationHint.fromJson(hint.toJson()))

        // Missing required macId or kind yields null.
        assertNull(NotificationHint.fromExtrasMap(emptyMap()))
        assertNull(NotificationHint.fromExtrasMap(mapOf(NotificationHint.EXTRA_MAC_ID to macId)))
        assertNull(NotificationHint.fromJson("""{"macId":"$macId"}"""))
        assertNull(NotificationHint.fromJson("not-json"))
    }

    @Test
    fun deepLinkTargetParsesTodoLinksOnlyAndRejectsInvalidIds() {
        assertEquals(
            DeepLinkTarget.Todo("a1b2c3d4-0000-4000-8000-000000000001"),
            DeepLinkTarget.fromUriString("askhuman://todo/a1b2c3d4-0000-4000-8000-000000000001"),
        )
        assertEquals(
            DeepLinkTarget.Todo("Abc_1-2"),
            DeepLinkTarget.fromUriString("ASKHUMAN://TODO/Abc_1-2"),
        )
        assertNull(DeepLinkTarget.fromUriString("askhuman://todo/"))
        assertNull(DeepLinkTarget.fromUriString("askhuman://todo/a/b"))
        assertNull(DeepLinkTarget.fromUriString("https://example.org/todo/abc"))
        assertNull(DeepLinkTarget.fromUriString(null))
    }

    @Test
    fun formatterMapsHeaderLinesPerMacGroupingAndAllPushBodyTemplates() {
        val strings = EnglishNotificationStrings

        // Session title leads when present; Mac name goes last in subtitle.
        val askWithSession = NotificationFormatter.formatPlain(
            macId = macId,
            plain = plain(kind = "ask", text = "Pick a database", session = "Storage migration"),
            strings = strings,
        )
        assertEquals(NotificationChannels.CHANNEL_ALERTS, askWithSession.channelId)
        assertEquals("mac_$macId", askWithSession.groupKey)
        assertEquals("Storage migration", askWithSession.title)
        assertEquals("Claude Code · SampleApp · Home Mac", askWithSession.subtitle)
        assertEquals("Pick a database", askWithSession.body)
        assertFalse(askWithSession.silent)
        assertFalse(askWithSession.cancelsExisting)
        assertEquals("Storage migration", askWithSession.hint.title)

        // Without session title, agent + project lead and Mac name is the subtitle.
        val confirmWithoutSession = NotificationFormatter.formatPlain(
            macId = macId,
            plain = plain(kind = "confirm", text = "Run deploy script"),
            strings = strings,
        )
        assertEquals("Claude Code · SampleApp", confirmWithoutSession.title)
        assertEquals("Home Mac", confirmWithoutSession.subtitle)
        assertEquals("Needs your confirmation: Run deploy script", confirmWithoutSession.body)

        // Empty text fallbacks and all follow / incomplete / note / resolved templates.
        assertEquals(
            "Needs your confirmation",
            NotificationFormatter.formatBody(DecryptedPush.Kind.Confirm, "  ", strings),
        )
        assertEquals("Note", NotificationFormatter.formatBody(DecryptedPush.Kind.Note, "", strings))
        assertEquals("Note: Build green", NotificationFormatter.formatBody(DecryptedPush.Kind.Note, "Build green", strings))
        assertEquals("Finished: All tests pass", NotificationFormatter.formatBody(DecryptedPush.Kind.FollowDone, "All tests pass", strings))
        assertEquals("Waiting for you", NotificationFormatter.formatBody(DecryptedPush.Kind.FollowWaiting, "", strings))
        assertEquals("Failed: Exit code 1", NotificationFormatter.formatBody(DecryptedPush.Kind.FollowFailed, "Exit code 1", strings))
        assertEquals(
            "Task incomplete: The Agent reached its run limit.",
            NotificationFormatter.formatBody(DecryptedPush.Kind.FollowIncomplete, "max_turns", strings),
        )
        assertEquals(
            "Task incomplete: The Agent stopped because it was not making progress.",
            NotificationFormatter.formatBody(DecryptedPush.Kind.FollowIncomplete, "no_progress", strings),
        )
        assertEquals(
            "Task incomplete: Custom reason",
            NotificationFormatter.formatBody(DecryptedPush.Kind.FollowIncomplete, "Custom reason", strings),
        )
        assertEquals("Task incomplete", NotificationFormatter.formatBody(DecryptedPush.Kind.FollowIncomplete, "", strings))

        // Resolved notifications cancel existing request notifications and omit preview hints.
        val resolved = NotificationFormatter.formatPlain(
            macId = macId,
            plain = plain(kind = "resolved", text = "answeredElsewhere: Feishu"),
            strings = strings,
        )
        assertEquals(NotificationChannels.CHANNEL_SILENT, resolved.channelId)
        assertTrue(resolved.silent)
        assertTrue(resolved.cancelsExisting)
        assertEquals("Answered on Feishu", resolved.body)
        assertNull(resolved.hint.title)
        assertNull(resolved.hint.body)

        assertEquals("Answered", NotificationFormatter.formatBody(DecryptedPush.Kind.Resolved, "answered", strings))
        assertEquals("Answered elsewhere", NotificationFormatter.formatBody(DecryptedPush.Kind.Resolved, "answeredElsewhere", strings))
        assertEquals("Cancelled", NotificationFormatter.formatBody(DecryptedPush.Kind.Resolved, "cancelled", strings))
        assertEquals("Expired", NotificationFormatter.formatBody(DecryptedPush.Kind.Resolved, "expired", strings))
        assertEquals("Handled elsewhere", NotificationFormatter.formatBody(DecryptedPush.Kind.Resolved, "other", strings))
    }

    @Test
    fun localeOptionMapsPreferencesCleanly() {
        assertEquals(AppLocaleOption.SYSTEM, AppLocaleOption.fromPreference(null))
        assertEquals(AppLocaleOption.SYSTEM, AppLocaleOption.fromPreference("system"))
        assertEquals(AppLocaleOption.ENGLISH, AppLocaleOption.fromPreference("en"))
        assertEquals(AppLocaleOption.ENGLISH, AppLocaleOption.fromPreference("en-US"))
        assertEquals(AppLocaleOption.SIMPLIFIED_CHINESE, AppLocaleOption.fromPreference("zh-CN"))
        assertEquals(AppLocaleOption.SIMPLIFIED_CHINESE, AppLocaleOption.fromPreference("zh-Hans"))
    }
}
