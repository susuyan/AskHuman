package com.naituw.humaninloop.app

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import com.naituw.humaninloop.app.notifications.AskHumanNotificationManager
import com.naituw.humaninloop.app.notifications.NotificationChannels
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.RequestSummary
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class NotificationReconciliationTest {
    @Test
    fun reportsBlockedRequestsIndependentlyOfTheRunningService() {
        val context = RuntimeEnvironment.getApplication()
        val system = context.getSystemService(NotificationManager::class.java)
        val manager = AskHumanNotificationManager(context)
        system.createNotificationChannel(
            NotificationChannel(NotificationChannels.CHANNEL_CONNECTION, "Service", NotificationManager.IMPORTANCE_LOW),
        )
        system.createNotificationChannel(
            NotificationChannel(NotificationChannels.CHANNEL_ALERTS, "Requests", NotificationManager.IMPORTANCE_NONE),
        )
        assertEquals(false, manager.isRequestChannelEnabled())
    }

    @Test
    fun snapshotsAndFoldedReadSetsPruneOnlyTheirAlertsAndKeepTheService() {
        val context = RuntimeEnvironment.getApplication()
        val system = context.getSystemService(NotificationManager::class.java)
        val manager = AskHumanNotificationManager(context)
        val alerts = NotificationChannels.CHANNEL_ALERTS
        val service = NotificationChannels.CHANNEL_CONNECTION
        for (channel in listOf(alerts, service)) {
            system.createNotificationChannel(NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_LOW))
        }
        fun post(mac: String, request: String?, id: Int) {
            val group = NotificationChannels.groupKeyForMac(mac)
            val tag = NotificationChannels.notificationTag(mac, request)
            system.notify(tag, id, Notification.Builder(context, alerts).setGroup(group).build())
            system.notify(
                NotificationChannels.groupSummaryId(mac),
                Notification.Builder(context, alerts).setGroup(group).setGroupSummary(true).build(),
            )
        }
        fun tags() = system.activeNotifications.map { it.tag ?: it.id.toString() }.toSet()
        system.notify(1, Notification.Builder(context, service).setOngoing(true).build())
        post("a", "question", 11)
        post("a", "note", 12)
        post("a", "ended", 13)
        post("b", "question", 14)
        post("b", null, 15)
        val beforeStartup = tags()
        manager.reconcileAlerts(EngineState())
        assertEquals(beforeStartup, tags())
        val first = MacState(
            id = "a", name = "Mac", macName = "Mac", link = MacLink.ONLINE, pairedAtMs = 1,
            caps = Caps(newTask = false, interject = false, watch = true),
        )
        val second = first.copy(id = "b", link = MacLink.MAC_OFFLINE)
        val state = EngineState(
            pairingsLoaded = true,
            macs = listOf(first, second),
            inbox = listOf("question", "note").map { id ->
                val summary = RequestSummary(
                    id, "ask", ProjectRef("project", "SampleApp"), AgentRef("agent", "Agent"),
                    createdAt = 1, preview = "Hello", contentHash = "hash", size = 16,
                )
                InboxItem("a", "Mac", id, summary, null, 1, true, RequestState.Pending)
            },
        )
        manager.reconcileAlerts(state)
        val other = setOf("1", "req:b:question", "mac:b:general", NotificationChannels.groupSummaryId("b").toString())
        assertEquals(other + setOf("req:a:question", "req:a:note", NotificationChannels.groupSummaryId("a").toString()), tags())
        manager.reconcileAlerts(state.copy(inbox = state.inbox.map { it.copy(unread = false) }))
        assertEquals(other, tags())
        manager.reconcileAlerts(state.copy(macs = listOf(first)))
        assertEquals(setOf("1"), tags())
        post("a", "new", 16)
        manager.reconcileAlerts(EngineState(pairingsLoaded = true))
        assertEquals(setOf("1"), tags())
    }
}
