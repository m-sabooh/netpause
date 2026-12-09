package com.example.netpause

import android.app.AlertDialog
import android.content.res.Configuration
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.example.netpause.theme.Deep
import com.example.netpause.theme.Soft
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Uses synthetic state only. No credentials are submitted and no router rules are changed. */
class ArabicScreensTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var controller: NetworkController
    private var savedLanguage = "system"
    private lateinit var savedState: NetworkState
    private val phone = RouterDevice("02:00:00:00:00:01", "Test phone", "192.0.2.1", true)
    private val pc = RouterDevice("02:00:00:00:00:02", "Test PC", "192.0.2.2")
    private val arabic by lazy {
        compose.activity.createConfigurationContext(Configuration(compose.activity.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("ar"))
        }).resources
    }

    @Before fun prepare() {
        controller = compose.activity.networkController
        savedLanguage = controller.preferences.getString("language", "system")!!
        compose.waitUntil(30_000) { !controller.state.busy }
        savedState = controller.state
        if (compose.onAllNodesWithTag("connection_screen").fetchSemanticsNodes().isNotEmpty()) tap("back")
        else tap("settings")
        tap("language_picker")
        tap("language_en")
        tap("language_picker")
        tap("language_ar")
    }

    @After fun restoreLanguage() {
        controller.preferences.edit { putString("language", savedLanguage) }
        compose.runOnIdle {
            setFixtureState(savedState)
            controller.updateWidgets()
        }
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performClick()
    private fun scrollTap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
    private fun dismissPauseSheet() {
        val distance = with(compose.density) { 310.dp.toPx() }
        val handle = compose.onNodeWithTag("sheet_handle", useUnmergedTree = true)
        handle.performTouchInput { swipe(center, center.copy(y = center.y + distance)) }
        handle.assertDoesNotExist()
    }

    private fun assertArabic(vararg strings: Int) {
        strings.forEach { compose.onAllNodesWithText(arabic.getString(it)).assertAny(hasText(arabic.getString(it))) }
    }

    private fun setFixtureState(state: NetworkState) {
        // Keep fixture injection in tests rather than adding a router bypass to the app.
        NetworkController::class.java.getDeclaredMethod("setState", NetworkState::class.java).apply {
            isAccessible = true
        }.invoke(controller, state)
    }

    private fun state(
        pause: RouterPause? = null, error: Int? = null, operation: NetworkOperation? = null, connected: Boolean = true,
    ) {
        compose.runOnIdle {
            setFixtureState(NetworkState(
                devices = if (connected) listOf(phone, pc) else emptyList(),
                pause = pause, operation = operation, connected = connected, stale = !connected || error != null, error = error,
            ))
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val drawn = CountDownLatch(1)
        compose.runOnUiThread {
            compose.activity.window.decorView.postOnAnimation {
                compose.activity.window.decorView.postOnAnimation { drawn.countDown() }
            }
        }
        assertTrue("The screen must draw before capture", drawn.await(5, TimeUnit.SECONDS))
        val directory = File(compose.activity.getExternalFilesDir(null), "arabic-review").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().also { bitmap ->
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun pauseSheetCollapsesQuicklyWhenLeavingCustomDuration() {
        tap("back")
        state()
        scrollTap("pause_all")
        val handle = compose.onNodeWithTag("sheet_handle", useUnmergedTree = true).assertIsDisplayed()
        val customField = compose.onNodeWithTag("pause_minutes")
        customField.assertDoesNotExist()
        tap("mode_custom")
        customField.assertIsDisplayed()
        val expandedTop = handle.fetchSemanticsNode().boundsInRoot.top
        compose.mainClock.autoAdvance = false
        val animatedTop = try {
            tap("mode_indefinite")
            repeat(7) {
                compose.mainClock.advanceTimeBy(64)
                compose.waitForIdle()
            }
            handle.fetchSemanticsNode().boundsInRoot.top
        } finally {
            compose.mainClock.autoAdvance = true
        }
        customField.assertDoesNotExist()
        compose.onNodeWithTag("mode_indefinite").assertIsSelected()
        val collapsedTop = handle.fetchSemanticsNode().boundsInRoot.top
        assertTrue("The sheet should complete at least 90% of its collapse within 450 ms",
            collapsedTop > expandedTop && animatedTop - expandedTop >= 0.9f * (collapsedTop - expandedTop))

        tap("preset_10")
        compose.onNodeWithTag("preset_10").assertIsSelected()
        compose.onNodeWithTag("mode_indefinite").assertIsNotSelected()
        dismissPauseSheet()
    }

    @Test fun everyScreenAndSheetUsesChosenArabicOnEnglishPhone() {
        assertArabic(R.string.settings, R.string.router_section, R.string.app_language, R.string.home_screen_widget)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(arabic.getString(R.string.settings)).onLast()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("The settings title must not break an Arabic word", 1, layouts.single().lineCount)
        screenshot("01-settings")
        tap("language_picker")
        screenshot("02-language-sheet")
        assertArabic(R.string.follow_phone)
        compose.onNodeWithTag("language_ar").assertIsSelected()
        tap("close_sheet")
        scrollTap("widget_duration")
        assertArabic(R.string.default_pause_duration, R.string.minutes, R.string.save_duration)
        screenshot("03-widget-duration")
        val defaultMinutes = compose.onNodeWithTag("widget_minutes")
        defaultMinutes.performScrollTo()
        defaultMinutes.performTextReplacement("0")
        defaultMinutes.assertTextContains("0")
        scrollTap("save_default")
        assertArabic(R.string.invalid_minutes)
        screenshot("03-settings-validation")
        tap("close_sheet")
        scrollTap("edit_connection")
        assertArabic(R.string.connection, R.string.login_note, R.string.username, R.string.password, R.string.remember_credentials)
        screenshot("04-connection")
        scrollTap("connect")
        assertArabic(R.string.connection_required)
        screenshot("05-connection-validation")
        tap("back")
        tap("back")
        screenshot("06-disconnected")

        state()
        assertArabic(R.string.no_active_pause, R.string.connected_devices)
        val you = arabic.getString(R.string.you)
        compose.onNodeWithTag("device_${phone.id}").assertTextEquals(phone.name, you)
        compose.onNodeWithTag("device_${pc.id}").assertTextEquals(pc.name)
        val phoneName = compose.onNodeWithText(phone.name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val phoneTag = compose.onNodeWithText(you, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("The tag must follow the phone name in Arabic reading order", phoneTag.right <= phoneName.left)
        compose.onNodeWithText(phone.ip).assertDoesNotExist()
        compose.onNodeWithText(pc.ip).assertDoesNotExist()
        screenshot("07-network")
        scrollTap("device_${phone.id}")
        assertArabic(R.string.ip_address, R.string.this_phone, R.string.choose_duration, R.string.rename_device)
        compose.onNodeWithText(phone.ip).assertIsDisplayed()
        compose.onNodeWithTag("close_sheet").assertDoesNotExist()
        screenshot("08-device-details")
        tap("rename")
        assertArabic(R.string.rename_device, R.string.device_name, R.string.name_local_note)
        compose.onNodeWithTag("sheet_handle", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("close_sheet").assertDoesNotExist()
        val renameBack = compose.onNodeWithTag("rename_back").assertContentDescriptionEquals(arabic.getString(R.string.back))
        val renameTitle = compose.onNodeWithText(arabic.getString(R.string.rename_device))
        assertTrue("Back should lead the rename header in RTL",
            renameTitle.fetchSemanticsNode().boundsInRoot.right <= renameBack.fetchSemanticsNode().boundsInRoot.left)
        screenshot("09-rename")
        compose.onNodeWithTag("device_name").performTextClearance()
        compose.onNodeWithTag("device_name").performImeAction()
        assertArabic(R.string.name_required)
        screenshot("10-rename-validation")
        tap("rename_back")
        compose.onNodeWithText(phone.ip).assertIsDisplayed()
        compose.onNodeWithTag("device_name").assertDoesNotExist()
        tap("rename")
        compose.onNodeWithTag("device_name").assertTextContains(phone.name)
        tap("rename_back")
        dismissPauseSheet()
        scrollTap("pause_all")
        assertArabic(R.string.pause_duration, R.string.custom_duration, R.string.pause_phone_note)
        compose.onNodeWithText(arabic.getString(R.string.everyone), substring = true).assertIsDisplayed()
        compose.onNodeWithTag("preset_20").assertIsSelected()
        compose.onNodeWithTag("pause_minutes").assertDoesNotExist()
        val tenMinutes = compose.onNodeWithTag("preset_10").fetchSemanticsNode().boundsInRoot
        val twentyMinutes = compose.onNodeWithTag("preset_20").fetchSemanticsNode().boundsInRoot
        assertEquals(tenMinutes.width, twentyMinutes.width, 1f)
        assertTrue("The presets must follow Arabic reading order", twentyMinutes.right <= tenMinutes.left)
        with(compose.density) {
            assertTrue("The preset target must be at least 48 dp", tenMinutes.height >= 48.dp.roundToPx())
        }
        screenshot("11-timed-pause")
        scrollTap("mode_custom")
        compose.onNodeWithTag("pause_minutes").performTextReplacement("0")
        scrollTap("confirm_pause")
        assertArabic(R.string.invalid_minutes)
        screenshot("12-pause-validation")
        compose.onNodeWithTag("pause_minutes").performTextReplacement("١٧")
        compose.onNodeWithTag("confirm_pause")
            .assertTextEquals(arabic.getQuantityString(R.plurals.pause_for_minutes, 17, "١٧"))
        scrollTap("mode_indefinite")
        assertArabic(R.string.until_i_resume, R.string.pause_phone_note)
        compose.onNodeWithTag("pause_minutes").assertDoesNotExist()
        screenshot("13-indefinite-pause")
        dismissPauseSheet()

        state(RouterPause("test", phone.id, 0L))
        assertArabic(R.string.internet_paused, R.string.until_you_resume, R.string.resume_internet)
        compose.onNodeWithText(phone.name).assertIsDisplayed()
        assertResumeIsOnlyPauseAction()
        screenshot("14-active-indefinite")

        state()
        scrollTap("device_${pc.id}")
        tap("device_pause")
        compose.onNodeWithText(arabic.getString(R.string.pause_phone_note)).assertDoesNotExist()
        state(RouterPause("test", phone.id, 0L))
        scrollTap("confirm_pause")
        assertArabic(R.string.replace_question, R.string.current, R.string.new_target, R.string.replace_note, R.string.replace_pause)
        screenshot("16-replacement")
        tap("keep_pause")

        state(RouterPause("test", "all", System.currentTimeMillis() + 600_000))
        assertArabic(R.string.internet_paused, R.string.everyone, R.string.resume_internet)
        compose.onNodeWithTag("countdown").assertIsDisplayed()
        assertResumeIsOnlyPauseAction()
        screenshot("17-active-timed")
        state(error = R.string.error_conflict)
        assertArabic(R.string.error_conflict, R.string.stale_status)
        screenshot("18-router-error")
        compose.mainClock.autoAdvance = false
        state(operation = NetworkOperation.ChangePause)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(350)
        compose.onAllNodesWithText(arabic.getString(R.string.checking)).assertCountEquals(1)
        screenshot("19-pending")
        state()
        compose.mainClock.autoAdvance = true
        lateinit var dialog: AlertDialog
        compose.runOnIdle {
            val builder = MainActivity::class.java.getDeclaredMethod("permissionDialog").apply {
                isAccessible = true
            }.invoke(compose.activity) as AlertDialog.Builder
            dialog = builder.setMessage(R.string.error_permission)
                .setPositiveButton(R.string.open_settings, null)
                .setNegativeButton(android.R.string.cancel, null).create()
            dialog.window?.setWindowAnimations(0)
            dialog.show()
            assertEquals(arabic.getString(R.string.open_settings), dialog.getButton(AlertDialog.BUTTON_POSITIVE).text)
            assertEquals(arabic.getString(android.R.string.cancel), dialog.getButton(AlertDialog.BUTTON_NEGATIVE).text)
        }
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5_000)
        screenshot("20-permission-dialog")
        compose.runOnIdle { dialog.dismiss() }
    }

    @Test fun englishDeviceRowsAreEasierToTapAndOpenDetails() {
        tap("language_picker")
        tap("language_en")
        tap("back")
        state()

        val device = compose.onNodeWithTag("device_${phone.id}")
        device.assertTextEquals(phone.name, "YOU")
        compose.onNodeWithTag("device_${pc.id}").assertTextEquals(pc.name)
        with(compose.density) {
            assertEquals(72.dp.roundToPx().toFloat(), device.fetchSemanticsNode().boundsInRoot.height, 1f)
            val pauseAll = compose.onNodeWithTag("pause_all").fetchSemanticsNode().boundsInRoot
            assertEquals(52.dp.roundToPx().toFloat(), pauseAll.height, 1f)
        }
        compose.onNodeWithText(phone.ip).assertDoesNotExist()
        compose.onNodeWithText(pc.ip).assertDoesNotExist()
        screenshot("24-device-rows-english")
        device.performClick()
        compose.onNodeWithText(phone.ip).assertIsDisplayed()
        compose.onNodeWithText("This phone").assertIsDisplayed()
        screenshot("28-device-details-english")
        tap("rename")
        compose.onNodeWithTag("sheet_handle", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("rename_back").assertContentDescriptionEquals("Back")
        screenshot("31-rename-english")
        tap("rename_back")
        compose.onNodeWithText(phone.ip).assertIsDisplayed()
        tap("device_pause")
        compose.onNodeWithText("Pause for 20 min").assertIsDisplayed()
        screenshot("29-pause-duration-english")
        dismissPauseSheet()

        state(RouterPause("test", phone.id, 0L))
        compose.onNodeWithText("Internet paused").assertIsDisplayed()
        compose.onNodeWithText(phone.name).assertIsDisplayed()
        assertResumeIsOnlyPauseAction()
        screenshot("27-active-pause-english")
        val resume = compose.onNodeWithTag("resume")
        val resumeTop = resume.fetchSemanticsNode().boundsInRoot.top
        state(RouterPause("test", phone.id, System.currentTimeMillis() + 1_182_000))
        compose.onNodeWithTag("countdown").assertIsDisplayed()
        assertEquals("Resume stays put when a timer is shown", resumeTop, resume.fetchSemanticsNode().boundsInRoot.top, 1f)
        screenshot("30-active-timed-english")
    }

    private fun assertResumeIsOnlyPauseAction() {
        compose.onNodeWithTag("resume").assertIsDisplayed().assertIsEnabled()
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("network_content"))).assertCountEquals(1)
    }

    @Test fun pullRefreshKeepsLoadedRowsInPlaceAndUsesSkeletonBeforeFirstLoad() {
        state()
        var refreshRequests = 0
        compose.runOnUiThread {
            compose.activity.setContent { NetPauseApp(controller, withPermission = { refreshRequests++ }) }
        }
        val device = compose.onNodeWithTag("device_${phone.id}")
        val initialBounds = device.fetchSemanticsNode().boundsInRoot
        val network = compose.onNodeWithTag("network_content")

        network.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, refreshRequests) }

        val refreshAction = compose.onNodeWithText("NetPause").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].single()
        compose.runOnIdle {
            assertEquals(arabic.getString(R.string.refresh_status), refreshAction.label)
            assertTrue(refreshAction.action())
            assertEquals(2, refreshRequests)
        }

        state(operation = NetworkOperation.Refresh)
        assertArabic(R.string.refreshing_devices)
        compose.onNodeWithTag("network_skeleton").assertDoesNotExist()
        assertEquals(initialBounds, device.fetchSemanticsNode().boundsInRoot)
        val pill = compose.onNodeWithTag("status_pill").fetchSemanticsNode().boundsInRoot
        val viewport = network.fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertTrue(pill.height >= 56.dp.roundToPx())
            assertEquals(36.dp.roundToPx().toFloat(), viewport.bottom - pill.bottom, 1f)
        }
        network.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(2, refreshRequests) }
        screenshot("21-pull-refresh")

        val motionEnabled = Settings.Global.getFloat(
            compose.activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) > 0f
        val skeleton = compose.onNodeWithTag("network_skeleton")
        fun placeholderColor() = skeleton.captureToImage().toPixelMap().let { it[it.width / 2, it.height / 8] }
        compose.mainClock.autoAdvance = false
        try {
            state(operation = NetworkOperation.Connect, connected = false)
            compose.mainClock.advanceTimeBy(64)
            skeleton.assertIsDisplayed()
            assertArabic(R.string.connecting_router)
            device.assertDoesNotExist()
            val initialColor = placeholderColor()
            screenshot("22-network-skeleton")
            compose.mainClock.advanceTimeBy(660)
            assertEquals("The skeleton should pulse when system animations are enabled", motionEnabled, initialColor != placeholderColor())
            if (motionEnabled) screenshot("23-network-skeleton-pulse")
        } finally {
            compose.mainClock.autoAdvance = true
        }

        state()
        device.assertIsDisplayed()
        compose.onNodeWithTag("status_pill").assertDoesNotExist()
    }

    @Test fun pullIndicatorRetractsOnReleaseAndStaysHiddenWhenRefreshFinishes() {
        state()
        val idleState = controller.state
        compose.runOnUiThread {
            compose.activity.setContent {
                NetPauseApp(controller, withPermission = { setFixtureState(idleState.copy(operation = NetworkOperation.Refresh)) })
            }
        }
        val network = compose.onNodeWithTag("network_content")
        val pill = compose.onNodeWithTag("status_pill")
        val indicatorRegionHeight = with(compose.density) { 160.dp.roundToPx() }
        fun indicatorColorPixels(): Int {
            val pixels = network.captureToImage().toPixelMap()
            return (0 until minOf(indicatorRegionHeight, pixels.height)).count { pixels[pixels.width / 2, it] == Soft }
        }
        fun assertPillShadowDuringFade(phase: String) {
            val bounds = pill.fetchSemanticsNode().boundsInRoot
            val viewport = network.fetchSemanticsNode().boundsInRoot
            val pixels = network.captureToImage().toPixelMap()
            val x = (bounds.center.x - viewport.left).roundToInt()
            val bottom = (bounds.bottom - viewport.top).roundToInt()
            with(compose.density) {
                val bodyY = bottom - 8.dp.roundToPx()
                val shadowY = bottom + 4.dp.roundToPx()
                val body = pixels[x, bodyY].luminance()
                assertTrue("The $phase sample should be mid-fade", body > Deep.luminance() && body < pixels[0, bodyY].luminance())
                assertTrue("The shadow should extend below the pill during $phase", pixels[x, shadowY].luminance() < pixels[0, shadowY].luminance())
            }
        }

        val idlePixels = indicatorColorPixels()
        val motionEnabled = Settings.Global.getFloat(
            compose.activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) > 0f
        compose.mainClock.autoAdvance = false
        try {
            network.performTouchInput { swipeDown() }
            compose.mainClock.advanceTimeBy(48)
            assertArabic(R.string.refreshing_devices)
            val enteringPill = pill.fetchSemanticsNode().boundsInRoot
            if (motionEnabled) {
                assertTrue("The arrow should still be visible as it retracts", indicatorColorPixels() > idlePixels)
                compose.mainClock.advanceTimeBy(64)
                assertPillShadowDuringFade("entry")
                screenshot("25-status-pill-entering")
            }

            compose.mainClock.advanceTimeBy(800)
            assertArabic(R.string.refreshing_devices)
            val settledPill = pill.fetchSemanticsNode().boundsInRoot
            if (motionEnabled) assertTrue("The pill should rise into place", enteringPill.top > settledPill.top)
            else assertEquals(settledPill, enteringPill)
            assertEquals("The arrow should finish retracting while the router is busy", idlePixels, indicatorColorPixels())

            compose.runOnIdle { setFixtureState(idleState) }
            compose.mainClock.advanceTimeBy(96)
            if (motionEnabled) {
                assertTrue("The pill should move down as it fades", pill.fetchSemanticsNode().boundsInRoot.top > settledPill.top)
                assertPillShadowDuringFade("exit")
                screenshot("26-status-pill-exiting")
            } else pill.assertDoesNotExist()
            assertEquals("Refresh completion should not bring the arrow back", idlePixels, indicatorColorPixels())
            compose.mainClock.advanceTimeBy(180)
            pill.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
