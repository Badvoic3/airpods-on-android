package app.pods.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import app.pods.R
import app.pods.aap.NoiseMode
import app.pods.service.ActionReceiver
import app.pods.state.Battery
import app.pods.state.Level
import app.pods.state.Link
import app.pods.state.PodsState
import app.pods.ui.MainActivity

object Notifications {
    const val STATUS_ID = 1
    private const val POPUP_ID = 2
    private const val EVENT_ID = 3
    private const val CH_STATUS = "status"
    private const val CH_POPUP = "popup"
    private const val CH_EVENTS = "events"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_STATUS, context.getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.channel_status_desc)
                    setShowBadge(false)
                },
                NotificationChannel(CH_POPUP, context.getString(R.string.channel_popup), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = context.getString(R.string.channel_popup_desc)
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
                NotificationChannel(CH_EVENTS, context.getString(R.string.channel_events), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    setShowBadge(false)
                },
            ),
        )
    }

    fun batteryLine(b: Battery): String {
        fun f(label: String, l: Level?) = l?.let { "$label ${it.percent}%${if (it.charging) " ⚡" else ""}" }
        return listOfNotNull(f("L", b.left), f("R", b.right), f("Case", b.case)).joinToString("  ·  ").ifEmpty { "—" }
    }

    fun status(context: Context, s: PodsState, liveUpdate: Boolean): Notification {
        val title = when (s.link) {
            Link.CONNECTING -> context.getString(R.string.status_connecting, s.name)
            else -> s.name
        }
        val mode = s.noiseMode?.label
        val b = Notification.Builder(context, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat_pods)
            .setContentTitle(title)
            .setContentText(listOfNotNull(batteryLine(s.battery), mode).joinToString("  ·  "))
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (s.canControl && s.model.hasAnc) {
            b.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, modeIcon(s.noiseMode)),
                    context.getString(R.string.action_switch_mode),
                    broadcast(context, ActionReceiver.ACTION_CYCLE),
                ).build(),
            )
        }
        if (liveUpdate && Build.VERSION.SDK_INT >= 36) promote(b, s)
        return b.build()
    }

    /** Android 16+ Live Update (One UI shows it in the Now Bar). */
    private fun promote(b: Notification.Builder, s: PodsState) {
        val headline = s.battery.headline ?: return
        runCatching {
            b.setStyle(
                Notification.ProgressStyle()
                    .setStyledByProgress(false)
                    .setProgress(headline)
                    .setProgressSegments(listOf(Notification.ProgressStyle.Segment(100))),
            )
            b.setShortCriticalText("$headline%")
            b.setRequestPromotedOngoing(true)
        }
    }

    fun updateStatus(context: Context, s: PodsState, liveUpdate: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        runCatching { nm.notify(STATUS_ID, status(context, s, liveUpdate)) }
    }

    /** Fallback when "Display over other apps" isn't granted. */
    fun popupFallback(context: Context, s: PodsState, showConnect: Boolean) {
        val b = Notification.Builder(context, CH_POPUP)
            .setSmallIcon(R.drawable.ic_stat_pods)
            .setContentTitle(s.name)
            .setContentText(batteryLine(s.battery))
            .setContentIntent(openApp(context))
            .setTimeoutAfter(8_000)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
        if (showConnect) b.addAction(Notification.Action.Builder(null, context.getString(R.string.action_connect), broadcast(context, ActionReceiver.ACTION_CONNECT)).build())
        notify(context, POPUP_ID, b.build())
    }

    fun movedAway(context: Context, name: String) = event(context, context.getString(R.string.event_moved, name), connect = true, label = R.string.action_move_back)

    fun takeoverFailed(context: Context, name: String) = event(context, context.getString(R.string.event_takeover_failed, name), connect = true)

    private fun event(context: Context, text: String, connect: Boolean, label: Int = R.string.action_connect) {
        val b = Notification.Builder(context, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_pods)
            .setContentTitle(text)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
        if (connect) b.addAction(Notification.Action.Builder(null, context.getString(label), broadcast(context, ActionReceiver.ACTION_CONNECT)).build())
        notify(context, EVENT_ID, b.build())
    }

    private fun notify(context: Context, id: Int, n: Notification) {
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    fun modeIcon(mode: NoiseMode?) = when (mode) {
        NoiseMode.NOISE_CANCELLATION -> R.drawable.ic_mode_anc
        NoiseMode.TRANSPARENCY -> R.drawable.ic_mode_transparency
        NoiseMode.ADAPTIVE -> R.drawable.ic_mode_adaptive
        NoiseMode.OFF -> R.drawable.ic_mode_off
        null -> R.drawable.ic_stat_pods
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun broadcast(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode(), Intent(context, ActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
