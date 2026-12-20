package com.example.netpause

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetHost
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.View
import android.widget.Button
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith

/** Applies the real RemoteViews, using synthetic state without sending router commands. */
@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private var savedLanguage = "system"
    private var savedMinutes = 15
    private val now = System.currentTimeMillis()
    private val phone = RouterDevice("02:00:00:00:00:01", "Test phone", "192.0.2.1", true)
    private val confirmed = NetworkState(devices = listOf(phone), connected = true, stale = false, checkedAt = now)

    @Before fun save() {
        savedLanguage = preferences.getString("language", "system")!!
        savedMinutes = preferences.getInt("widgetMinutes", 15)
    }

    @After fun restore() {
        preferences.edit { putString("language", savedLanguage); putInt("widgetMinutes", savedMinutes) }
    }

    private fun render(state: NetworkState, remembered: Boolean = true, names: Map<String, String> = emptyMap(),
        widthDp: Int = 360, heightDp: Int = 230): View {
        lateinit var view: View
        instrumentation.runOnMainSync {
            view = NetPauseWidget.renderer(context, state, names, remembered, now)(widthDp, heightDp).apply(context, FrameLayout(context))
            val density = context.resources.displayMetrics.density
            // A launcher repeats layout when drawing resolves inherited RTL padding.
            repeat(3) {
                view.measure(View.MeasureSpec.makeMeasureSpec((widthDp * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((heightDp * density).toInt(), View.MeasureSpec.EXACTLY))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(frame))
                frame.recycle()
            }
            assertFalse("Widget layout must settle before checking bounds", view.isLayoutRequested)
        }
        return view
    }

    private fun View.label(id: Int) = findViewById<TextView>(id).text.toString()

    // Approximate two to four cells on each axis, including the phone's 156 x 188dp default.
    private val launcherSizes = listOf(156, 242, 328).flatMap { width ->
        listOf(188, 290, 392).map { height -> width to height }
    }

    @Test fun controlsAndCountdownFitAcrossLauncherSizes() {
        val density = context.resources.displayMetrics.density
        val breakpoints = listOf(140, 210, 300).flatMap { width ->
            listOf(140, 180, 250, 370).map { height -> width to height }
        }
        val sizes = breakpoints + launcherSizes + listOf(414 to 188, 156 to 494, 414 to 494)
        val states = listOf(
            confirmed,
            confirmed.copy(pause = RouterPause("fixture", "all", now + 600_000)),
            confirmed.copy(pause = RouterPause("fixture", phone.id, 0)),
            confirmed.copy(operation = NetworkOperation.Refresh),
            confirmed.copy(stale = true, error = R.string.error_wifi),
            NetworkState(),
            confirmed.copy(error = R.string.error_permission),
            confirmed.copy(error = R.string.error_login),
            confirmed.copy(pause = RouterPause("fixture", phone.id, now + 40_000_000)),
        )
        for (language in listOf("en", "ar")) {
            preferences.edit { putString("language", language); putInt("widgetMinutes", 15) }
            for ((width, height) in sizes) {
                for ((index, state) in states.withIndex()) {
                    val names = if (state.pause?.let { it.target == phone.id && it.deadline > 0 } == true) {
                        mapOf(phone.id to "Very long living room tablet name")
                    } else emptyMap()
                    val view = render(state, names = names, widthDp = width, heightDp = height)
                    val scenario = "$language ${width}x$height state $index"
                    val timed = (state.pause?.deadline ?: 0L) > now
                    val clock = view.findViewById<Chronometer>(R.id.widget_countdown)
                    assertEquals(scenario, timed, clock.visibility == View.VISIBLE)
                    assertEquals(scenario, !state.busy && height >= 250 && state.checkedAt > 0 &&
                        state.error !in listOf(R.string.error_permission, R.string.error_login),
                        view.findViewById<View>(R.id.widget_checked).visibility == View.VISIBLE)
                    val icons = listOf(R.id.widget_brand, R.id.widget_inline_brand).map { view.findViewById<android.widget.ImageView>(it) }
                    val icon = icons.single { it.visibility == View.VISIBLE }
                    assertTrue("$scenario missing icon", icon.drawable != null && icon.width > 0 && icon.height > 0)
                    if (state == confirmed) {
                        val first = view.findViewById<Button>(R.id.widget_pause)
                        val second = view.findViewById<Button>(R.id.widget_timed)
                        if (width >= 300 && height < 250) {
                            assertEquals(scenario, language == "ar", first.left > second.left)
                            assertEquals(scenario, first.height, second.height)
                        } else {
                            assertTrue(scenario, first.bottom < second.top)
                            assertEquals(scenario, first.width, second.width)
                        }
                    }
                    for (id in listOf(R.id.widget_pause, R.id.widget_timed, R.id.widget_primary, R.id.widget_header,
                        R.id.widget_title, R.id.widget_countdown, R.id.widget_brand, R.id.widget_inline_brand, R.id.widget_checked)) {
                        val child = view.findViewById<View>(id)
                        val parent = child.parent as View
                        if (child.visibility != View.VISIBLE || parent.visibility != View.VISIBLE) continue
                        val label = "$scenario ${context.resources.getResourceEntryName(id)}"
                        assertTrue("$label outside parent", child.left >= 0 && child.top >= 0 &&
                            child.right <= parent.width && child.bottom <= parent.height)
                        if (child is Button) {
                            assertTrue("$label touch target", minOf(child.height, child.width) >= 48 * density - 1)
                            assertTrue("$label font", child.textSize in (14 * density - 1)..(19 * density + 1))
                        }
                        if (child is TextView) {
                            assertTrue("$label clipped vertically: ${child.layout.height} in ${child.height}", child.extendedPaddingTop + child.layout.height +
                                child.extendedPaddingBottom <= child.height)
                            if (id == R.id.widget_title && names.isNotEmpty()) continue
                            for (line in 0 until child.layout.lineCount) {
                                assertEquals("$label truncated", 0, child.layout.getEllipsisCount(line))
                                assertTrue("$label clipped horizontally", child.layout.getLineMax(line) <= child.width - child.totalPaddingLeft - child.totalPaddingRight + 1)
                            }
                        }
                    }
                    if (timed) {
                        assertEquals(scenario, 1, clock.layout.lineCount)
                        assertEquals(scenario, clock.text.length, clock.layout.getLineEnd(0))
                        if (state.pause?.target == "all") assertTrue("$scenario timer too small", clock.textSize >= 24 * density - 1)
                    }
                }
            }
        }
        val provider = AppWidgetManager.getInstance(context).installedProviders.single {
            it.provider == ComponentName(context, NetPauseWidget::class.java)
        }
        assertTrue(provider.minResizeWidth <= 140 * density + 1)
        assertTrue(provider.minResizeHeight <= 140 * density + 1)
    }

    @Test fun idleAndEveryActivePauseStateRenderInBothLanguages() {
        for (language in listOf("en", "ar")) {
            preferences.edit { putString("language", language); putInt("widgetMinutes", 20) }
            val resources = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag(language))
            }).resources
            val idle = render(confirmed)
            assertEquals(resources.getString(R.string.until_i_resume), idle.label(R.id.widget_pause))
            assertEquals(resources.getQuantityString(R.plurals.widget_duration_minutes, 20, 20), idle.label(R.id.widget_timed))
            assertEquals(View.VISIBLE, idle.findViewById<View>(R.id.widget_timed).visibility)
            assertEquals(if (language == "ar") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR, idle.layoutDirection)
            for (size in listOf(idle, render(confirmed, widthDp = 250))) {
                for (id in listOf(R.id.widget_pause, R.id.widget_timed)) {
                    val button = size.findViewById<Button>(id)
                    val parent = button.parent as View
                    assertTrue("Both $language actions must stay inside the widget", button.left >= 0 && button.right <= parent.width)
                }
            }
            for (target in listOf("all", phone.id)) for (deadline in listOf(0L, now + 600_000)) {
                val active = render(confirmed.copy(pause = RouterPause("fixture", target, deadline)))
                assertEquals(resources.getString(R.string.widget_resume_short), active.label(R.id.widget_primary))
                assertEquals(View.GONE, active.findViewById<View>(R.id.widget_timed).visibility)
                val countdown = active.findViewById<Chronometer>(R.id.widget_countdown)
                assertEquals(if (deadline > 0) View.VISIBLE else View.GONE, countdown.visibility)
                assertTrue(countdown.isCountDown)
                if (target == phone.id) assertTrue(active.label(R.id.widget_title).contains(resources.getString(R.string.this_phone)))
            }
        }
        val renamed = render(confirmed.copy(pause = RouterPause("fixture", phone.id, 0)), names = mapOf(phone.id to "Family tablet"))
        assertTrue(renamed.label(R.id.widget_title).contains("Family tablet"))
    }

    @Test fun pendingFailureExpiredAndMissingLoginNeverShowPauseActions() {
        for (state in listOf(confirmed.copy(operation = NetworkOperation.Refresh), confirmed.copy(stale = true),
            confirmed.copy(error = R.string.error_wifi, stale = true),
            confirmed.copy(pause = RouterPause("expired", "all", now - 1)))) {
            val view = render(state)
            assertEquals(View.GONE, view.findViewById<View>(R.id.widget_timed).visibility)
            assertEquals(View.GONE, view.findViewById<View>(R.id.widget_countdown).visibility)
            val primary = view.findViewById<Button>(R.id.widget_primary)
            assertEquals(if (state.busy) View.GONE else View.VISIBLE, primary.visibility)
            assertEquals(!state.busy, primary.isEnabled)
        }
        preferences.edit { putString("language", "en") }
        assertEquals("Open app", render(confirmed, remembered = false).label(R.id.widget_primary))
        assertEquals("Open app", render(confirmed.copy(error = R.string.error_permission)).label(R.id.widget_primary))
        val provider = AppWidgetManager.getInstance(context).installedProviders.find {
            it.provider == ComponentName(context, NetPauseWidget::class.java)
        }
        assertNotNull("Widget must be discoverable by a launcher", provider)
        @Suppress("DEPRECATION")
        assertFalse(context.packageManager.getReceiverInfo(ComponentName(context, NetPauseWidget::class.java), 0).exported)
    }

    @Test fun realWidgetHostReceivesBackgroundWorkerSetupState() {
        assumeTrue("This host test must not load a household login", !AppStorage(context).hasCredentials)
        preferences.edit { putString("language", "en") }
        val host = AppWidgetHost(context, 799)
        var id = AppWidgetManager.INVALID_APPWIDGET_ID
        val automation = instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_USE_ACCESSIBILITY)
        var permissionHeld = false
        try {
            automation.adoptShellPermissionIdentity("android.permission.BIND_APPWIDGET")
            permissionHeld = true
            id = host.allocateAppWidgetId()
            val manager = AppWidgetManager.getInstance(context)
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, NetPauseWidget::class.java)))
            automation.dropShellPermissionIdentity()
            permissionHeld = false
            lateinit var view: android.appwidget.AppWidgetHostView
            instrumentation.runOnMainSync {
                host.startListening()
                view = host.createView(context, id, manager.getAppWidgetInfo(id))
            }
            val timeout = android.os.SystemClock.elapsedRealtime() + 15_000
            var label = ""
            while (label != "Open app" && android.os.SystemClock.elapsedRealtime() < timeout) {
                instrumentation.runOnMainSync { label = view.findViewById<Button>(R.id.widget_primary)?.text?.toString() ?: "" }
                if (label != "Open app") android.os.SystemClock.sleep(50)
            }
            assertEquals("The provider must deliver a usable setup action", "Open app", label)

            val work = WorkManager.getInstance(context)
            fun scheduledRefresh() = work.getWorkInfosForUniqueWork(PERIODIC_WIDGET_WORK)
                .get(5, TimeUnit.SECONDS).single { !it.state.isFinished }
            val refresh = scheduledRefresh()
            assertNotNull(refresh.periodicityInfo)
            instrumentation.runOnMainSync {
                repeat(3) { NetPauseWidget().onUpdate(context, manager, intArrayOf(id)) }
            }
            assertEquals("Extra widget updates must keep the same refresh schedule", refresh.id, scheduledRefresh().id)
        } finally {
            try { if (permissionHeld) automation.dropShellPermissionIdentity() }
            finally {
                instrumentation.runOnMainSync { host.stopListening() }
                if (id != AppWidgetManager.INVALID_APPWIDGET_ID) host.deleteAppWidgetId(id)
            }
        }
    }

    @Test fun captureWidgetStatesForVisualReview() {
        val directory = File(context.getExternalFilesDir(null), "widget-review").apply { mkdirs() }
        for (language in listOf("en", "ar")) {
            preferences.edit { putString("language", language); putInt("widgetMinutes", 15) }
            val states = listOf("idle" to confirmed,
                "all-timed" to confirmed.copy(pause = RouterPause("fixture", "all", now + 600_000)),
                "device-indefinite" to confirmed.copy(pause = RouterPause("fixture", phone.id, 0)),
                "pending" to confirmed.copy(operation = NetworkOperation.Refresh),
                "error" to confirmed.copy(stale = true, error = R.string.error_wifi))
            for ((name, state) in states) for ((width, height) in launcherSizes) {
                val view = render(state, widthDp = width, heightDp = height)
                instrumentation.runOnMainSync {
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    view.draw(android.graphics.Canvas(bitmap))
                    File(directory, "$language-$width-$height-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
        }
    }
}
