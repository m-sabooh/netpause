package com.example.netpause

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import androidx.core.graphics.toColorInt
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val WIDGET_ACTION = "com.example.netpause.WIDGET_ACTION"
private const val ACTION_WORK = "widget-action"
private const val EXPIRY_WORK = "widget-expiry"
internal const val PERIODIC_WIDGET_WORK = "widget-periodic"

// Use the same dp thresholds for the responsive map and the size options on older launchers.
private const val MEDIUM_WIDTH = 210
private const val WIDE_WIDTH = 300
private const val STANDARD_HEIGHT = 180
private const val TALL_HEIGHT = 250
private const val EXTRA_TALL_HEIGHT = 370

class NetPauseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids(context).isEmpty()) return
        // Finishing one-shot work can change the package's receivers and trigger onUpdate again.
        val request = PeriodicWorkRequestBuilder<WidgetWorker>(30, TimeUnit.MINUTES)
            .setInputData(workDataOf("command" to WidgetAction.Refresh.name)).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_WIDGET_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        context.networkController.updateWidgets()
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WIDGET_ACTION -> {
                val action = WidgetAction.entries.find { it.name == intent.getStringExtra("command") } ?: return
                enqueue(context, action, intent.getStringExtra("expected") ?: "",
                    intent.getStringExtra("host") ?: "", intent.getIntExtra("minutes", 15))
            }
            Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                enqueue(context, WidgetAction.Refresh)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        context.networkController.updateWidgets()
    }

    override fun onDisabled(context: Context) {
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(EXPIRY_WORK)
        work.cancelUniqueWork(PERIODIC_WIDGET_WORK)
    }

    companion object {
        internal fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, NetPauseWidget::class.java))

        internal fun enqueue(context: Context, action: WidgetAction, expected: String = "", host: String = "", minutes: Int = 15) {
            if (ids(context).isEmpty()) return
            val request = OneTimeWorkRequestBuilder<WidgetWorker>().setInputData(workDataOf(
                "command" to action.name, "expected" to expected, "host" to host, "minutes" to minutes,
                "issuedAt" to System.currentTimeMillis(),
            ))
            if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(context).enqueueUniqueWork(ACTION_WORK, ExistingWorkPolicy.KEEP, request.build())
            context.networkController.updateWidgets()
        }

        internal fun update(context: Context, state: NetworkState, names: Map<String, String>) {
            val widgets = ids(context)
            if (widgets.isEmpty()) return
            val manager = AppWidgetManager.getInstance(context)
            val render = renderer(context, state, names)
            if (Build.VERSION.SDK_INT >= 31) {
                // Each dimension varies independently, including wide two-row and tall two-column widgets.
                val layouts = buildMap {
                    val widths = listOf(140, MEDIUM_WIDTH, WIDE_WIDTH)
                    val heights = listOf(140, STANDARD_HEIGHT, TALL_HEIGHT, EXTRA_TALL_HEIGHT)
                    for (width in widths) for (height in heights) {
                        put(SizeF(width.toFloat(), height.toFloat()), render(width, height))
                    }
                }
                manager.updateAppWidget(widgets, RemoteViews(layouts))
            } else for (id in widgets) {
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                manager.updateAppWidget(id, render(width, height))
            }
            if (!state.busy) {
                val deadline = state.pause?.deadline ?: 0L
                val work = WorkManager.getInstance(context)
                if (!state.stale && deadline > System.currentTimeMillis()) {
                    // shortcut: Android may defer the expiry display refresh, revisit if an exact visual cutoff is needed.
                    val request = OneTimeWorkRequestBuilder<WidgetWorker>()
                        .setInputData(workDataOf("command" to WidgetAction.Refresh.name))
                        .setInitialDelay(deadline - System.currentTimeMillis() + 1000, TimeUnit.MILLISECONDS).build()
                    work.enqueueUniqueWork(EXPIRY_WORK, ExistingWorkPolicy.REPLACE, request)
                } else work.cancelUniqueWork(EXPIRY_WORK)
            }
        }

        internal fun renderer(context: Context, state: NetworkState, names: Map<String, String>,
            remembered: Boolean = AppStorage(context).hasCredentials, now: Long = System.currentTimeMillis()
        ): (Int, Int) -> RemoteViews {
            val preferences = AppStorage(context).preferences
            val configuration = Configuration(context.resources.configuration).apply {
                val language = preferences.getString("language", "system")!!
                if (language != "system") setLocale(Locale.forLanguageTag(language))
            }
            val localized = context.createConfigurationContext(configuration)
            val resources = localized.resources
            fun text(id: Int) = resources.getString(id)
            val pause = state.pause
            val expired = pause != null && pause.deadline > 0 && pause.deadline <= now
            val problem = state.stale || !state.connected || expired
            val setup = !remembered || state.error in setOf(R.string.error_storage, R.string.error_permission, R.string.error_login)
            val minutes = preferences.getInt("widgetMinutes", 15)
            val openApp = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            fun action(command: WidgetAction): PendingIntent {
                val expected = widgetPauseKey(pause)
                val host = preferences.getString("address", "192.168.1.1")!!
                val intent = Intent(context, NetPauseWidget::class.java).setAction(WIDGET_ACTION).apply {
                    // Identity includes the displayed pause, so updating widgets never retargets an old tap.
                    data = ("netpause://widget/" + android.net.Uri.encode("$command|$host|$expected|$minutes")).toUri()
                    putExtra("command", command.name); putExtra("expected", expected)
                    putExtra("host", host); putExtra("minutes", minutes)
                }
                return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val target = pause?.target
            val name = when (target) {
                null -> null
                "all" -> text(R.string.everyone)
                else -> names[target] ?: state.devices.find { it.id == target }?.let {
                    if (it.isThisPhone) text(R.string.this_phone) else it.name
                } ?: text(R.string.widget_selected_device)
            }
            val ready = !state.busy && !problem && !setup && state.error == null
            val idle = ready && pause == null
            val timed = ready && pause != null && pause.deadline > now
            val title = when {
                state.busy -> text(R.string.widget_checking)
                state.error == R.string.error_permission -> text(R.string.widget_permission)
                !remembered -> text(R.string.widget_setup_note)
                setup -> text(R.string.widget_login)
                state.error == R.string.error_wifi -> text(R.string.widget_wifi)
                state.error != null -> text(R.string.widget_failed)
                expired -> text(R.string.widget_expired)
                problem -> text(R.string.widget_unknown)
                pause == null -> text(R.string.widget_pause_short)
                timed -> name
                pause.target == "all" -> text(R.string.widget_all_paused)
                else -> resources.getString(R.string.widget_target_paused, name)
            }
            val checked = if (!state.busy && !setup && state.checkedAt > 0) resources.getString(R.string.widget_checked,
                android.text.format.DateFormat.getTimeFormat(localized).format(java.util.Date(state.checkedAt))) else null
            val error = if (state.busy) null else state.error?.let(::text)
            val description = listOfNotNull(text(R.string.widget_open_app), title, error, checked).joinToString(". ")
            val untilResume = text(R.string.until_i_resume)
            val pauseAll = text(R.string.pause_everyone)
            val wideTitle = if (idle) text(R.string.pause_all_devices) else title
            val duration = resources.getQuantityString(R.plurals.widget_duration_minutes, minutes, minutes)
            val primaryLabel = text(when {
                setup -> R.string.widget_open_app
                ready -> R.string.widget_resume_short
                else -> R.string.widget_refresh
            })
            val primaryAction = when {
                idle || state.busy -> null
                setup -> openApp
                ready -> action(WidgetAction.Resume)
                else -> action(WidgetAction.Refresh)
            }
            val indefiniteAction = if (idle) action(WidgetAction.Indefinite) else null
            val timedAction = if (idle) action(WidgetAction.Timed) else null
            val remaining = ((pause?.deadline ?: now) - now).coerceAtLeast(0)
            val base = SystemClock.elapsedRealtime() + remaining

            return { width, height ->
                val narrow = width < MEDIUM_WIDTH
                val wide = width >= WIDE_WIDTH
                val short = height < STANDARD_HEIGHT
                val tall = height >= TALL_HEIGHT
                val extraTall = height >= EXTRA_TALL_HEIGHT
                val sideBySide = idle && wide && !tall
                val layout = if (sideBySide) R.layout.netpause_widget else R.layout.netpause_widget_compact
                val buttonSize = when {
                    narrow -> if (tall) 16 else 14
                    sideBySide -> 16
                    wide -> 19
                    else -> 17
                }
                val titleSize = when {
                    short -> 14
                    narrow -> 16
                    !tall -> 17
                    wide && extraTall -> 21
                    else -> 19
                }
                val showChecked = checked != null && tall
                fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
                val edge = dp(if (!narrow && tall) 14 else 8)
                // Preserve both 48dp actions and the taller Arabic line at the resize floor.
                val vertical = if (extraTall) edge else dp(8)
                val top = if (idle && short) 0 else vertical
                val views = RemoteViews(context.packageName, layout)
                fun visible(id: Int, show: Boolean) = views.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
                fun size(id: Int, sp: Int) = views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp.toFloat())

                views.setInt(android.R.id.background, "setLayoutDirection", configuration.layoutDirection)
                views.setViewPadding(android.R.id.background, edge, top, edge, vertical)
                views.setContentDescription(R.id.widget_header, description)
                views.setOnClickPendingIntent(R.id.widget_header, openApp)
                val iconAbove = tall || (!short && !idle && !timed)
                visible(R.id.widget_brand, iconAbove)
                visible(R.id.widget_inline_brand, !iconAbove)
                views.setTextViewText(R.id.widget_title, if (wide) wideTitle else title)
                views.setInt(R.id.widget_title, "setMaxLines", if (idle || timed) 1 else 2)
                size(R.id.widget_title, titleSize)
                views.setTextViewText(R.id.widget_checked, checked)
                visible(R.id.widget_checked, showChecked)

                visible(R.id.widget_countdown, timed)
                views.setChronometerCountDown(R.id.widget_countdown, true)
                views.setChronometer(R.id.widget_countdown, base, null, timed)
                // Bound the timer independently of the available space. Auto-size still fits hours.
                if (Build.VERSION.SDK_INT >= 31) {
                    val clockHeight = when {
                        short -> 36
                        narrow || !tall -> 44
                        wide && extraTall -> 76
                        else -> 60
                    }
                    views.setViewLayoutHeight(R.id.widget_countdown, clockHeight.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                } else if (Build.VERSION.SDK_INT < 26) {
                    size(R.id.widget_countdown, if (remaining >= 3_600_000) 24 else 30)
                }

                visible(R.id.widget_pause, idle)
                visible(R.id.widget_timed, idle)
                size(R.id.widget_pause, buttonSize)
                size(R.id.widget_timed, buttonSize)
                views.setTextViewText(R.id.widget_pause, untilResume)
                views.setTextViewText(R.id.widget_timed, duration)
                views.setContentDescription(R.id.widget_pause, "$pauseAll. $untilResume")
                views.setContentDescription(R.id.widget_timed, "$pauseAll. $duration")
                views.setOnClickPendingIntent(R.id.widget_pause, indefiniteAction)
                views.setOnClickPendingIntent(R.id.widget_timed, timedAction)

                visible(R.id.widget_primary, !idle && !state.busy)
                size(R.id.widget_primary, maxOf(16, buttonSize))
                views.setTextViewText(R.id.widget_primary, primaryLabel)
                views.setInt(R.id.widget_primary, "setBackgroundResource",
                    if (ready) R.drawable.widget_primary else R.drawable.widget_secondary)
                views.setTextColor(R.id.widget_primary, (if (ready) "#FFFFFF" else "#142D25").toColorInt())
                views.setBoolean(R.id.widget_primary, "setEnabled", !state.busy)
                views.setOnClickPendingIntent(R.id.widget_primary, primaryAction)
                views
            }
        }
    }
}

class WidgetWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val command = WidgetAction.entries.find { it.name == inputData.getString("command") } ?: return Result.failure()
        // WorkManager can restart after process death. Reconcile writes instead of replaying them.
        val action = if (runAttemptCount > 0) WidgetAction.Refresh else command
        val controller = applicationContext.networkController
        controller.widgetAction(action, inputData.getString("expected") ?: "",
            inputData.getString("host") ?: "", inputData.getLong("issuedAt", 0), inputData.getInt("minutes", 15)).join()
        return if (controller.state.error == null) Result.success() else Result.failure()
    }
}
