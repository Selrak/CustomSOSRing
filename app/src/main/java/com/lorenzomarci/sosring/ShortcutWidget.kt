package com.lorenzomarci.sosring

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import java.util.UUID

/** Home screen widget: the same shortcuts as the app, one tap each. */
class ShortcutWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAP -> intent.data?.schemeSpecificPart?.let { tap(context, it) }
            ACTION_REFRESH -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    private fun tap(context: Context, shortcutId: String) {
        val store = TemporaryAuthorizationStore(context)
        val shortcut = store.shortcuts().firstOrNull { it.id == shortcutId } ?: return refresh(context)
        val now = System.currentTimeMillis()
        val before = store.all()
        val after = TemporaryAccessRules.tap(before, shortcut, now, UUID.randomUUID().toString(), store.nightHours)
        if (after == before) return   // a double tap
        store.save(after)
        after.firstOrNull { it.shortcutId == shortcutId && (it.stoppedMillis == now || it.activatedMillis == now) }?.let {
            if (it.stoppedMillis != null) TemporaryEscalation.accessStopped(context, it.id)
            Toast.makeText(context, AccessLabels.names(context, it.people, it.everyone) + " " +
                if (it.stoppedMillis != null) context.getString(R.string.access_stopped) else AccessLabels.running(context, it, now),
                Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val ACTION_TAP = "fr.selrak.appelsurgents.SHORTCUT_TAP"
        private const val ACTION_REFRESH = "fr.selrak.appelsurgents.WIDGET_REFRESH"
        private const val COLUMNS = 2
        private const val ROW_DP = 60
        private const val NOTE_DP = 32
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        /** Called at each change of the accesses, the shortcuts or the pause. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, ShortcutWidget::class.java))
            if (ids.isEmpty()) return
            val store = TemporaryAuthorizationStore(context)
            val pauseUntil = PrefsManager(context).pauseUntil
            val now = System.currentTimeMillis()
            val accesses = store.all()
            val shortcuts = store.shortcuts()
            ids.forEach { id ->
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                manager.updateAppWidget(id, render(context, shortcuts, accesses, pauseUntil, height, now))
            }
            // The tiles change by themselves when an access starts or ends; no need to wake the phone up.
            val next = (accesses.flatMap { listOfNotNull(it.startMillis, it.endMillis) } + pauseUntil)
                .filter { it > now && it != PausePolicy.UNTIL_LIFTED }.minOrNull()
            val alarms = context.getSystemService(AlarmManager::class.java)
            val refresh = PendingIntent.getBroadcast(context, 0,
                Intent(context, ShortcutWidget::class.java).setAction(ACTION_REFRESH), FLAGS)
            if (next == null) alarms.cancel(refresh) else alarms.set(AlarmManager.RTC, next + 1_000L, refresh)
        }

        private fun render(
            context: Context, shortcuts: List<AccessShortcut>, accesses: List<TemporaryAuthorization>,
            pauseUntil: Long, heightDp: Int, now: Long
        ): RemoteViews {
            val pkg = context.packageName
            val root = RemoteViews(pkg, R.layout.widget_shortcuts)
            val note = when {
                PausePolicy.isPaused(pauseUntil, now) -> context.getString(R.string.status_paused)
                shortcuts.isEmpty() -> context.getString(R.string.widget_empty)
                else -> null
            }
            root.setTextViewText(R.id.widgetNote, note.orEmpty())
            root.setViewVisibility(R.id.widgetNote, if (note == null) View.GONE else View.VISIBLE)
            root.setOnClickPendingIntent(R.id.widgetRoot, PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), FLAGS))
            root.removeAllViews(R.id.widgetRows)
            val room = heightDp - 12 - if (note == null) 0 else NOTE_DP
            val rows = if (heightDp == 0) 2 else (room / ROW_DP).coerceAtLeast(1)
            shortcuts.take(rows * COLUMNS).chunked(COLUMNS).forEach { pair ->
                val row = RemoteViews(pkg, R.layout.widget_row)
                pair.forEach { s ->
                    val running = accesses.firstOrNull { it.shortcutId == s.id && TemporaryAuthorizationPolicy.isActive(it, now) }
                    val tile = RemoteViews(pkg, if (running == null) R.layout.widget_tile else R.layout.widget_tile_on)
                    tile.setTextViewText(R.id.tileTitle, AccessLabels.names(context, s.people, s.everyone))
                    tile.setTextViewText(R.id.tileDetail, running?.let { AccessLabels.running(context, it, now) } ?: AccessLabels.shortcut(context, s))
                    tile.setOnClickPendingIntent(R.id.tile, PendingIntent.getBroadcast(context, 0,
                        Intent(context, ShortcutWidget::class.java).setAction(ACTION_TAP).setData(Uri.fromParts("shortcut", s.id, null)), FLAGS))
                    row.addView(R.id.widgetRow, tile)
                }
                if (pair.size < COLUMNS) row.addView(R.id.widgetRow, RemoteViews(pkg, R.layout.widget_tile_empty))
                root.addView(R.id.widgetRows, row)
            }
            return root
        }
    }
}
