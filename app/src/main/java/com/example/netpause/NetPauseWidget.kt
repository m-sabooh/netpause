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
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.text.BidiFormatter
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val WIDGET_ACTION = "com.example.netpause.WIDGET_ACTION"
private const val ACTION_WORK = "widget-action"
private const val EXPIRY_WORK = "widget-expiry"
internal const val PERIODIC_WIDGET_WORK = "widget-periodic"

// Responsive dp breakpoints shared across API 31+ SizeF maps and older launcher size options.
private const val STRIP_HEIGHT = 140
private const val SHORT_HEIGHT = 180
private const val TALL_HEIGHT = 240
private const val EXTRA_TALL_HEIGHT = 340
private const val WIDE_WIDTH = 240
private const val FULL_WIDE_WIDTH = 290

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
                val layouts = buildMap {
                    val widths = listOf(110, WIDE_WIDTH, FULL_WIDE_WIDTH)
                    val heights = listOf(64, STRIP_HEIGHT, SHORT_HEIGHT, TALL_HEIGHT)
                    for (width in widths) for (height in heights) {
                        put(SizeF(width.toFloat(), height.toFloat()), render(width, height))
                    }
                }
                manager.updateAppWidget(widgets, RemoteViews(layouts))
            } else {
                val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
                for (id in widgets) {
                    val options = manager.getAppWidgetOptions(id)
                    val rawWidth = options.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
                    val rawHeight = options.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                    val width = if (rawWidth > 0) rawWidth else 156
                    val height = if (rawHeight > 0) rawHeight else 188
                    manager.updateAppWidget(id, render(width, height))
                }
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

        internal fun formatWidgetNumber(value: Int, locale: Locale): String {
            val symbols = DecimalFormatSymbols.getInstance(locale)
            if (locale.language == "ar") symbols.zeroDigit = '٠'
            return DecimalFormat("0", symbols).format(value)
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
            val locale = configuration.locales[0] ?: Locale.getDefault()
            val rtl = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val bidi = BidiFormatter.getInstance(rtl)
            fun text(id: Int) = resources.getString(id)
            fun color(id: Int) = ContextCompat.getColor(localized, id)

            val pause = state.pause
            val expired = pause != null && pause.deadline > 0 && pause.deadline <= now
            val problem = state.stale || !state.connected || expired
            val setup = !remembered || state.error in setOf(R.string.error_storage, R.string.error_permission, R.string.error_login)
            val ready = !state.busy && !problem && !setup && state.error == null
            val idle = ready && pause == null
            val active = ready && pause != null
            val timed = active && pause.deadline > now
            val indefinite = active && !timed
            val setupOnly = !state.busy && setup && state.error == null
            val isError = !state.busy && !ready && !setupOnly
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
            val rawName = when (target) {
                null -> null
                "all" -> text(R.string.everyone)
                else -> names[target] ?: state.devices.find { it.id == target }?.let {
                    if (it.isThisPhone) text(R.string.this_phone) else it.name
                } ?: text(R.string.widget_selected_device)
            }
            val wrappedName = rawName?.let { bidi.unicodeWrap(it) }

            val timeFormat = DateFormat.getTimeFormat(localized)
            val checked = if (!state.busy && !setup && state.checkedAt > 0) {
                resources.getString(R.string.widget_checked, bidi.unicodeWrap(timeFormat.format(Date(state.checkedAt))))
            } else null
            val resumesAt = if (timed) {
                resources.getString(R.string.remaining_until, bidi.unicodeWrap(timeFormat.format(Date(pause.deadline))))
            } else null
            val errorDetail = if (state.busy) null else state.error?.let(::text)

            val busyLabel = text(if (state.operation == NetworkOperation.ChangePause) R.string.widget_updating else R.string.widget_checking)
            val title = when {
                state.busy -> busyLabel
                state.error == R.string.error_permission -> text(R.string.widget_permission)
                !remembered -> text(R.string.widget_setup_note)
                setup -> text(R.string.widget_login)
                state.error == R.string.error_wifi -> text(R.string.widget_wifi)
                state.error == R.string.error_midnight -> text(R.string.widget_midnight)
                state.error == R.string.error_conflict -> text(R.string.widget_conflict)
                state.error != null -> text(R.string.widget_failed)
                expired -> text(R.string.widget_expired)
                problem -> text(R.string.widget_unknown)
                pause == null -> text(R.string.widget_pause_short)
                else -> wrappedName ?: text(R.string.widget_selected_device)
            }
            val wideTitle = if (idle) text(R.string.pause_all_devices) else title
            val stripActiveTitle = when {
                indefinite && target == "all" -> text(R.string.widget_all_paused)
                indefinite && wrappedName != null -> resources.getString(R.string.widget_target_paused, wrappedName)
                else -> title
            }

            val subtitleText = when {
                timed -> resumesAt
                indefinite -> text(R.string.until_you_resume)
                idle -> text(R.string.no_active_pause)
                isError -> errorDetail
                else -> null
            }

            val formattedMinutes = formatWidgetNumber(minutes, locale)
            val durationLabel = resources.getQuantityString(R.plurals.widget_minutes_label, minutes, formattedMinutes)
            val untilResume = text(R.string.until_i_resume)
            val untilShort = text(R.string.until_resumed)

            val primaryLabel = text(when {
                setup -> R.string.widget_open_app
                active -> R.string.widget_resume_short
                else -> R.string.widget_refresh
            })
            val primaryAction = when {
                idle || state.busy -> null
                setup -> openApp
                active -> action(WidgetAction.Resume)
                else -> action(WidgetAction.Refresh)
            }
            val primaryCd = when {
                active && wrappedName != null -> resources.getString(R.string.widget_resume_target, wrappedName)
                else -> primaryLabel
            }
            val timedAction = if (idle) action(WidgetAction.Timed) else null
            val indefiniteAction = if (idle) action(WidgetAction.Indefinite) else null
            val refreshAction = if (!state.busy && !setup) action(WidgetAction.Refresh) else null

            // Status-first accessibility summary so TalkBack leads with pause state, target, and resume time.
            val statusSummary = when {
                active && target == "all" -> text(R.string.widget_all_paused)
                active && wrappedName != null -> resources.getString(R.string.widget_target_paused, wrappedName)
                else -> title
            }
            val openDescription = listOfNotNull(statusSummary, resumesAt, if (isError) errorDetail else null, checked, text(R.string.widget_open_app))
                .joinToString(". ")

            val backgroundRes = when {
                state.busy || setupOnly -> R.drawable.widget_background_checking
                isError -> R.drawable.widget_background_error
                active -> R.drawable.widget_background_active
                else -> R.drawable.widget_background
            }
            val pillBgRes = when {
                isError -> R.drawable.widget_pill_error
                active -> R.drawable.widget_pill_paused
                else -> R.drawable.widget_pill_online
            }
            val pillDotRes = if (isError) R.drawable.widget_dot_error else R.drawable.widget_dot_lime
            val pillLabel = text(when {
                active -> R.string.widget_status_paused
                setupOnly -> R.string.widget_status_setup
                state.error == R.string.error_wifi || problem -> R.string.widget_status_offline
                isError -> R.string.widget_status_alert
                else -> R.string.widget_status_online
            })
            val pillTextColor = color(when {
                isError -> R.color.widget_error_accent
                active -> R.color.widget_lime
                else -> R.color.widget_pill_online_text
            })
            val titleColor = color(if (isError) R.color.widget_error_ink else R.color.widget_hero_ink)
            val subColor = color(if (isError) R.color.widget_error_sub else R.color.widget_sub_ink)
            val primaryBgRes = if (active || setupOnly) R.drawable.widget_primary else R.drawable.widget_error_button
            val primaryTextColor = color(if (active || setupOnly) R.color.widget_on_lime else R.color.widget_error_ink)
            val primaryIconRes = when {
                active -> R.drawable.ic_widget_play
                !setup -> R.drawable.ic_widget_refresh
                else -> 0
            }
            val errorIconRes = if (state.error == R.string.error_wifi) R.drawable.ic_widget_wifi_off else R.drawable.ic_widget_info
            val targetIconRes = if (target == "all") R.drawable.ic_widget_router else R.drawable.ic_widget_smartphone

            val remaining = ((pause?.deadline ?: now) - now).coerceAtLeast(0)
            val base = SystemClock.elapsedRealtime() + remaining
            val textScale = resources.configuration.fontScale.coerceIn(1.0f, 1.22f)

            return { width, height ->
                val strip = height < STRIP_HEIGHT
                val short = !strip && height < SHORT_HEIGHT
                val tall = height >= TALL_HEIGHT
                val extraTall = height >= EXTRA_TALL_HEIGHT
                val wide = width >= WIDE_WIDTH
                val fullWide = width >= FULL_WIDE_WIDTH

                val layout = when {
                    strip -> R.layout.netpause_widget_strip
                    wide -> R.layout.netpause_widget
                    else -> R.layout.netpause_widget_compact
                }

                fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
                val views = RemoteViews(context.packageName, layout)
                fun visible(id: Int, show: Boolean) = views.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
                fun scaledText(id: Int, baseSp: Float) =
                    views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, baseSp * textScale)

                views.setInt(android.R.id.background, "setLayoutDirection", configuration.layoutDirection)
                views.setInt(android.R.id.background, "setBackgroundResource", backgroundRes)

                if (strip) {
                    val padH = dp(if (wide) 10 else 8)
                    val padV = dp(if (height < 76) 6 else 8)
                    views.setViewPadding(android.R.id.background, padH, padV, padH, padV)

                    val showStripBody = !(idle && !wide)
                    visible(R.id.widget_body, showStripBody)
                    visible(R.id.widget_brand, !isError)
                    visible(R.id.widget_error_icon, isError)
                    if (isError) views.setImageViewResource(R.id.widget_error_icon, errorIconRes)
                    views.setContentDescription(R.id.widget_open_area, openDescription)
                    views.setOnClickPendingIntent(R.id.widget_open_area, openApp)

                    views.setTextViewText(R.id.widget_title, if (active) stripActiveTitle else title)
                    views.setTextColor(R.id.widget_title, titleColor)
                    scaledText(R.id.widget_title, if (wide) 14f else 13f)

                    visible(R.id.widget_countdown, timed)
                    views.setChronometerCountDown(R.id.widget_countdown, true)
                    views.setChronometer(R.id.widget_countdown, base, null, timed)
                    if (Build.VERSION.SDK_INT < 26) scaledText(R.id.widget_countdown, if (remaining >= 3_600_000) 16f else 20f)

                    val stripSub = if (idle) text(R.string.widget_status_online) else subtitleText
                    val showStripSub = !timed && !state.busy && stripSub != null && wide && height >= 76
                    visible(R.id.widget_subtitle, showStripSub)
                    if (showStripSub) {
                        views.setTextViewText(R.id.widget_subtitle, stripSub)
                        views.setTextColor(R.id.widget_subtitle, subColor)
                        scaledText(R.id.widget_subtitle, 11f)
                    }

                    visible(R.id.widget_progress, state.busy)
                    visible(R.id.widget_idle_actions, idle)
                    val showStripIcons = fullWide
                    visible(R.id.widget_timed_icon, showStripIcons)
                    visible(R.id.widget_pause_icon, showStripIcons)
                    val stripBtnSp = if (wide) 12.5f else 11.5f
                    scaledText(R.id.widget_timed_label, stripBtnSp)
                    scaledText(R.id.widget_pause_label, stripBtnSp)
                    views.setTextViewText(R.id.widget_timed_label, durationLabel)
                    views.setTextViewText(R.id.widget_pause_label, untilShort)
                    views.setContentDescription(R.id.widget_timed, resources.getString(R.string.widget_pause_timed_cd, durationLabel))
                    views.setContentDescription(R.id.widget_pause, text(R.string.widget_pause_indefinite_cd))
                    views.setOnClickPendingIntent(R.id.widget_timed, timedAction)
                    views.setOnClickPendingIntent(R.id.widget_pause, indefiniteAction)

                    visible(R.id.widget_primary, !idle && !state.busy)
                    views.setInt(R.id.widget_primary, "setBackgroundResource", primaryBgRes)
                    visible(R.id.widget_primary_icon, primaryIconRes != 0 && wide)
                    if (primaryIconRes != 0) views.setImageViewResource(R.id.widget_primary_icon, primaryIconRes)
                    views.setTextViewText(R.id.widget_primary_label, primaryLabel)
                    views.setTextColor(R.id.widget_primary_label, primaryTextColor)
                    scaledText(R.id.widget_primary_label, if (wide) 13f else 12f)
                    views.setContentDescription(R.id.widget_primary, primaryCd)
                    views.setBoolean(R.id.widget_primary, "setEnabled", !state.busy)
                    views.setOnClickPendingIntent(R.id.widget_primary, primaryAction)
                } else {
                    val padH = dp(when {
                        extraTall && wide -> 14
                        wide || tall -> 12
                        short -> 8
                        else -> 10
                    })
                    val padV = dp(when {
                        short -> 4
                        extraTall && wide -> 14
                        tall -> 12
                        else -> 8
                    })
                    views.setViewPadding(android.R.id.background, padH, padV, padH, padV)

                    val inlineFloorIdle = short && idle && !wide
                    visible(R.id.widget_top_bar, true)
                    visible(R.id.widget_brand, true)
                    visible(R.id.widget_status_pill, !state.busy && !inlineFloorIdle)
                    visible(R.id.widget_inline_title, inlineFloorIdle)

                    views.setInt(R.id.widget_status_pill, "setBackgroundResource", pillBgRes)
                    views.setImageViewResource(R.id.widget_status_dot, pillDotRes)
                    views.setTextViewText(R.id.widget_status_label, pillLabel)
                    views.setTextColor(R.id.widget_status_label, pillTextColor)
                    scaledText(R.id.widget_status_label, 11f)

                    if (inlineFloorIdle) {
                        views.setTextViewText(R.id.widget_inline_title, title)
                        views.setTextColor(R.id.widget_inline_title, titleColor)
                        scaledText(R.id.widget_inline_title, 13.5f)
                    }

                    val showCheckedTop = checked != null && fullWide && !state.busy
                    visible(R.id.widget_checked_top, showCheckedTop)
                    if (showCheckedTop) {
                        views.setTextViewText(R.id.widget_checked_top, checked)
                        views.setTextColor(R.id.widget_checked_top, subColor)
                        scaledText(R.id.widget_checked_top, 11f)
                    }

                    val showRefreshIcon = refreshAction != null && !inlineFloorIdle && !short
                    visible(R.id.widget_refresh_icon, showRefreshIcon)
                    views.setOnClickPendingIntent(R.id.widget_refresh_icon, refreshAction)

                    views.setContentDescription(R.id.widget_open_area, openDescription)
                    views.setOnClickPendingIntent(R.id.widget_open_area, openApp)

                    // Leave widget_body without an explicit contentDescription so TalkBack reads the live Chronometer.
                    visible(R.id.widget_body, !inlineFloorIdle)
                    views.setOnClickPendingIntent(R.id.widget_body, openApp)

                    visible(R.id.widget_progress, state.busy)
                    visible(R.id.widget_error_icon, isError && !short)
                    if (isError) views.setImageViewResource(R.id.widget_error_icon, errorIconRes)

                    visible(R.id.widget_target_icon, active && !short)
                    if (active) views.setImageViewResource(R.id.widget_target_icon, targetIconRes)

                    val titleSp = when {
                        short -> 13f
                        tall && wide -> 19f
                        tall -> 17f
                        else -> 15f
                    }
                    views.setTextViewText(R.id.widget_title, if (wide) wideTitle else title)
                    views.setTextColor(R.id.widget_title, titleColor)
                    views.setInt(R.id.widget_title, "setMaxLines", if (idle || timed) 1 else 2)
                    scaledText(R.id.widget_title, titleSp)

                    visible(R.id.widget_countdown, timed)
                    views.setChronometerCountDown(R.id.widget_countdown, true)
                    views.setChronometer(R.id.widget_countdown, base, null, timed)
                    if (Build.VERSION.SDK_INT >= 31) {
                        val clockHeight = when {
                            short -> 26
                            extraTall && wide -> 64
                            tall -> 46
                            else -> 32
                        }
                        views.setViewLayoutHeight(R.id.widget_countdown, clockHeight.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                    } else if (Build.VERSION.SDK_INT < 26) {
                        scaledText(R.id.widget_countdown, if (remaining >= 3_600_000) 22f else 28f)
                    }

                    val showSubtitle = subtitleText != null && !state.busy && !short && when {
                        timed -> true
                        indefinite -> true
                        idle -> tall
                        isError -> tall
                        else -> false
                    }
                    visible(R.id.widget_subtitle, showSubtitle)
                    if (showSubtitle) {
                        views.setTextViewText(R.id.widget_subtitle, subtitleText)
                        views.setTextColor(R.id.widget_subtitle, subColor)
                        views.setInt(R.id.widget_subtitle, "setMaxLines", if (isError && tall) 2 else 1)
                        scaledText(R.id.widget_subtitle, 11f)
                    }

                    val showCheckedBody = checked != null && tall && !showCheckedTop && !state.busy
                    visible(R.id.widget_checked, showCheckedBody)
                    if (showCheckedBody) {
                        views.setTextViewText(R.id.widget_checked, checked)
                        views.setTextColor(R.id.widget_checked, subColor)
                        scaledText(R.id.widget_checked, 11f)
                    }

                    val btnSp = when {
                        short -> 12f
                        wide && !fullWide -> 12.5f
                        fullWide && tall -> 14.5f
                        fullWide -> 14f
                        tall -> 13.5f
                        else -> 13f
                    }
                    if (Build.VERSION.SDK_INT >= 31) {
                        val actionHeight = if (tall) 52f else 48f
                        views.setViewLayoutHeight(R.id.widget_timed, actionHeight, TypedValue.COMPLEX_UNIT_DIP)
                        views.setViewLayoutHeight(R.id.widget_pause, actionHeight, TypedValue.COMPLEX_UNIT_DIP)
                        views.setViewLayoutHeight(R.id.widget_primary, actionHeight, TypedValue.COMPLEX_UNIT_DIP)
                    }

                    visible(R.id.widget_idle_actions, idle)
                    visible(R.id.widget_timed, idle)
                    visible(R.id.widget_pause, idle)
                    visible(R.id.widget_timed_icon, true)
                    visible(R.id.widget_pause_icon, true)
                    scaledText(R.id.widget_timed_label, btnSp)
                    scaledText(R.id.widget_pause_label, btnSp)
                    views.setTextViewText(R.id.widget_timed_label, durationLabel)
                    views.setTextViewText(R.id.widget_pause_label, untilResume)
                    views.setContentDescription(R.id.widget_timed, resources.getString(R.string.widget_pause_timed_cd, durationLabel))
                    views.setContentDescription(R.id.widget_pause, text(R.string.widget_pause_indefinite_cd))
                    views.setOnClickPendingIntent(R.id.widget_timed, timedAction)
                    views.setOnClickPendingIntent(R.id.widget_pause, indefiniteAction)

                    visible(R.id.widget_primary, !idle && !state.busy)
                    views.setInt(R.id.widget_primary, "setBackgroundResource", primaryBgRes)
                    visible(R.id.widget_primary_icon, primaryIconRes != 0)
                    if (primaryIconRes != 0) views.setImageViewResource(R.id.widget_primary_icon, primaryIconRes)
                    views.setTextViewText(R.id.widget_primary_label, primaryLabel)
                    views.setTextColor(R.id.widget_primary_label, primaryTextColor)
                    scaledText(R.id.widget_primary_label, btnSp)
                    views.setContentDescription(R.id.widget_primary, primaryCd)
                    views.setBoolean(R.id.widget_primary, "setEnabled", !state.busy)
                    views.setOnClickPendingIntent(R.id.widget_primary, primaryAction)
                }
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
