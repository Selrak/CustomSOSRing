package com.lorenzomarci.sosring

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat

/** The single permanent notification: the VIPs, and once unfolded the running accesses with their buttons. */
object MonitoringNotification {
    // As in notif_access_row.xml.
    private const val NAME_SP = 15f
    private const val DETAIL_SP = 13f
    private const val BUTTON_SP = 13f
    private const val BUTTON_SPACE_DP = 22
    private const val MORE_DP = 50
    private const val PANEL_MARGINS_DP = 96
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun build(context: Context, channelId: String, actionsFor: String? = null): Notification {
        val prefs = PrefsManager(context)
        val now = System.currentTimeMillis()
        val pauseUntil = prefs.pauseUntil
        val paused = PausePolicy.isPaused(pauseUntil, now)
        val running = MonitoringNoticePolicy.running(TemporaryAuthorizationStore(context).all(), now)
        val title = title(context, prefs.getContacts().size, running.size, pauseUntil, now)
        fun base() = NotificationCompat.Builder(context, channelId)
            .setContentTitle(title)
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(context, null))
        val builder = base().setOngoing(true)
            .setDeleteIntent(send(context, MonitoringNotificationReceiver.ACTION_SWIPED, null))
        if (running.isNotEmpty() && !paused) {
            builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomBigContentView(unfolded(context, title, running, actionsFor, now))
                // Shown instead when the phone hides the content on the lock screen: no name.
                .setPublicVersion(base().build())
        }
        return builder.build()
    }

    fun title(context: Context, vips: Int, accesses: Int, pauseUntil: Long, now: Long): String {
        val res = context.resources
        val access = when {
            pauseUntil == PausePolicy.UNTIL_LIFTED -> context.getString(R.string.notif_accesses_paused)
            PausePolicy.isPaused(pauseUntil, now) ->
                context.getString(R.string.notif_accesses_paused_until, AccessLabels.moment(context, pauseUntil, now))
            accesses > 0 -> res.getQuantityString(R.plurals.notif_accesses, accesses, accesses)
            else -> null
        }
        // Without any VIP, "0 VIP" is only worth saying when there is nothing else to say.
        val vip = if (vips > 0 || access == null) res.getQuantityString(R.plurals.notif_vips, vips, vips) else null
        return listOfNotNull(vip, access).joinToString(" · ")
    }

    /** The buttons are only shown for [actionsFor]; the other lines have a "⋯", which leaves room for the names. */
    private fun unfolded(context: Context, title: String, running: List<TemporaryAuthorization>, actionsFor: String?, now: Long): RemoteViews {
        val pkg = context.packageName
        val root = RemoteViews(pkg, R.layout.notif_accesses)
        root.setTextViewText(R.id.notifTitle, title)
        root.removeAllViews(R.id.notifRows)
        val shown = MonitoringNoticePolicy.shownLines(running.size,
            MonitoringNoticePolicy.maxLines(context.resources.configuration.fontScale))
        running.take(shown).forEach { a ->
            val names = AccessLabels.names(context, a)
            val parts = AccessLabels.parts(context, a)
            val row = RemoteViews(pkg, R.layout.notif_access_row)
            val extension = AccessLabels.extension(context, TemporaryAccessRules.defaultExtension(a))
            val actions = a.id == actionsFor
            val width = if (actions) textWidth(context, listOfNotNull(extension.takeIf { a.endMillis != null }, context.getString(R.string.access_stop)))
                else textWidth(context, emptyList()) - MORE_DP * context.resources.displayMetrics.density
            row.setTextViewText(R.id.notifName, if (a.everyone || (a.groups.size == 1 && parts.size == 1)) names else NoticeText.names(parts,
                context.getString(R.string.several_contacts)) { measure(context, it, NAME_SP, true) <= width })
            row.setTextViewText(R.id.notifDetail, AccessLabels.running(context, a, now).takeIf { measure(context, it, DETAIL_SP, false) <= width }
                ?: AccessLabels.runningShort(context, a, now))
            row.setContentDescription(R.id.notifAccess, names + ", " + AccessLabels.running(context, a, now))
            row.setOnClickPendingIntent(R.id.notifAccess, open(context, a.id))
            row.setViewVisibility(R.id.notifActions, if (actions) View.GONE else View.VISIBLE)
            row.setContentDescription(R.id.notifActions, context.getString(R.string.notif_actions) + ", " + names)
            row.setOnClickPendingIntent(R.id.notifActions, send(context, MonitoringNotificationReceiver.ACTION_MORE, a.id))
            row.setTextViewText(R.id.notifExtend, extension)
            row.setContentDescription(R.id.notifExtend, "$extension, $names")
            row.setViewVisibility(R.id.notifExtend, if (!actions || a.endMillis == null) View.GONE else View.VISIBLE)
            row.setOnClickPendingIntent(R.id.notifExtend, send(context, MonitoringNotificationReceiver.ACTION_EXTEND, a.id))
            row.setViewVisibility(R.id.notifStop, if (actions) View.VISIBLE else View.GONE)
            row.setContentDescription(R.id.notifStop, context.getString(R.string.access_stop) + ", " + names)
            row.setOnClickPendingIntent(R.id.notifStop, send(context, MonitoringNotificationReceiver.ACTION_STOP, a.id))
            root.addView(R.id.notifRows, row)
        }
        val others = running.size - shown
        root.setViewVisibility(R.id.notifMore, if (others == 0) View.GONE else View.VISIBLE)
        if (others > 0) root.setTextViewText(R.id.notifMore, context.resources.getQuantityString(R.plurals.notif_others, others, others))
        return root
    }

    /** Room left by the buttons on a line. The panel is as wide as the phone held upright, even when it is turned. */
    private fun textWidth(context: Context, buttons: List<String>): Float {
        val density = context.resources.displayMetrics.density
        return (context.resources.configuration.smallestScreenWidthDp - PANEL_MARGINS_DP) * density -
            buttons.sumOf { (measure(context, it, BUTTON_SP, true) + BUTTON_SPACE_DP * density).toDouble() }.toFloat()
    }

    private fun measure(context: Context, text: String, sp: Float, bold: Boolean): Float = Paint().apply {
        typeface = Typeface.create("sans-serif-medium".takeIf { bold } ?: "sans-serif", Typeface.NORMAL)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
    }.measureText(text)

    private fun open(context: Context, accessId: String?): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply {
            // The data makes one PendingIntent per access.
            accessId?.let { setData(Uri.fromParts("access", it, null)).putExtra(MainActivity.EXTRA_SHOW_ACCESS, it) }
        }, FLAGS)

    private fun send(context: Context, action: String, accessId: String?): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, MonitoringNotificationReceiver::class.java).setAction(action).apply {
            accessId?.let { data = Uri.fromParts("access", it, null) }
        }, FLAGS)

    /** Does not wake the phone up: the notification only has to be right when someone looks at it. */
    fun scheduleRefresh(context: Context, at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val refresh = send(context, MonitoringNotificationReceiver.ACTION_REFRESH, null)
        when {
            at == null -> alarms.cancel(refresh)
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms() -> alarms.setExact(AlarmManager.RTC, at + 500L, refresh)
            else -> alarms.set(AlarmManager.RTC, at + 500L, refresh)
        }
    }
}

/** The buttons of the notification, its swipe and its refresh at the right time. */
class MonitoringNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart
        when (intent.action) {
            ACTION_SWIPED -> CallMonitorService.getInstance()?.onNotificationSwiped()
            ACTION_REFRESH -> CallMonitorService.getInstance()?.refreshNotification()
            ACTION_MORE -> id?.let { CallMonitorService.getInstance()?.showActions(it) }
            ACTION_EXTEND -> edit(context, id) { a, now -> TemporaryAccessRules.extend(a, TemporaryAccessRules.defaultExtension(a), now) }
            ACTION_STOP -> edit(context, id) { a, now -> TemporaryAccessRules.stop(a, now) }
        }
    }

    /** An access that ended while its button was still shown must not start again. */
    private fun edit(context: Context, id: String?, change: (TemporaryAuthorization, Long) -> TemporaryAuthorization) {
        if (CallMonitorService.getInstance()?.takeActions(id) == false) return
        val store = TemporaryAuthorizationStore(context)
        val now = System.currentTimeMillis()
        store.save(store.all().map { if (it.id == id && TemporaryAccessRules.isCurrent(it, now)) change(it, now) else it })
        // A reminder in progress ends with its access.
        if (store.pendingEscalation?.authorizationId == id && store.all().none { it.id == id && TemporaryAccessRules.isCurrent(it, now) }) {
            TemporaryEscalation.cancel(context, "access stopped", EventReason.ACCESS_OVER)
        }
    }

    companion object {
        const val ACTION_SWIPED = "fr.selrak.appelsurgents.NOTICE_SWIPED"
        const val ACTION_REFRESH = "fr.selrak.appelsurgents.NOTICE_REFRESH"
        const val ACTION_MORE = "fr.selrak.appelsurgents.ACCESS_ACTIONS"
        const val ACTION_EXTEND = "fr.selrak.appelsurgents.ACCESS_EXTEND"
        const val ACTION_STOP = "fr.selrak.appelsurgents.ACCESS_STOP"
    }
}
