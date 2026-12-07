package com.example.netpause

import androidx.core.content.edit

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.netpause.theme.NetPauseTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private enum class Destination { Network, Settings, Connection }
private enum class Sheet { Device, Compose, Rename, Targets, Replace, Language, WidgetDuration }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NetPauseApp(
    controller: NetworkController,
    withPermission: (() -> Unit) -> Unit,
) {
    val state = controller.state
    var language by rememberSaveable { mutableStateOf(controller.preferences.getString("language", "system")!!) }
    val baseContext = LocalContext.current
    val systemConfiguration = LocalConfiguration.current
    val configuration = remember(language, systemConfiguration) {
        Configuration(systemConfiguration).apply {
            if (language != "system") setLocale(Locale.forLanguageTag(language))
        }
    }
    val localizedContext = remember(baseContext, configuration) { baseContext.createConfigurationContext(configuration) }
    val direction = if (configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
    val motion = rememberMotionEnabled()

    // Popup and dialog hosts replace LocalContext with the activity's context.
    CompositionLocalProvider(LocalContext provides localizedContext, LocalConfiguration provides configuration,
        LocalResources provides localizedContext.resources,
        LocalLayoutDirection provides direction, LocalMotionEnabled provides motion, LocalDevices provides state.devices) {
        NetPauseTheme {
            var destination by rememberSaveable {
                mutableStateOf(if (state.connected || controller.hasRememberedLogin) Destination.Network else Destination.Connection)
            }
            var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
            var selectedTarget by rememberSaveable { mutableStateOf("") }
            var initiallyTimed by rememberSaveable { mutableStateOf(true) }
            val activeTarget = state.pause?.target
            val deadline = state.pause?.deadline ?: 0L
            val names = controller.names
            val address = controller.address
            var widgetMinutes by remember { mutableIntStateOf(controller.preferences.getInt("widgetMinutes", 15)) }
            var connected by remember { mutableStateOf(false) }
            var observedConnected by rememberSaveable { mutableStateOf(state.connected) }
            var observedRevision by rememberSaveable { mutableIntStateOf(state.connectionRevision) }
            var pendingTarget by rememberSaveable { mutableStateOf<String?>(null) }
            var pendingMinutes by rememberSaveable { mutableStateOf<Int?>(null) }
            var notice by rememberSaveable { mutableStateOf<Int?>(null) }
            var celebrate by remember { mutableStateOf(false) }
            val busy = state.busy
            val progress = when (state.operation) {
                NetworkOperation.Connect -> R.string.connecting_router
                NetworkOperation.Refresh -> R.string.refreshing_devices
                NetworkOperation.ChangePause -> R.string.checking
                null -> null
            }
            val scope = rememberCoroutineScope()
            val keyboard = LocalSoftwareKeyboardController.current
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val screenState = rememberSaveableStateHolder()
            val navigationDistance = with(LocalDensity.current) { 18.dp.roundToPx() }
            val pillTravel = with(LocalDensity.current) { 12.dp.roundToPx() }

            fun hideSheet() {
                keyboard?.hide()
                scope.launch { sheetState.hide(); sheet = null }
            }
            fun openComposer(target: String, timed: Boolean = true) {
                if (busy) return
                selectedTarget = target
                initiallyTimed = timed
                sheet = Sheet.Compose
            }
            fun refresh() {
                if (controller.state.busy) return
                withPermission {
                    if (!controller.state.busy) {
                        notice = null
                        controller.refresh()
                    }
                }
            }
            fun changePause(target: String?, minutes: Int?) {
                if (busy) return
                pendingTarget = target
                pendingMinutes = minutes
                notice = null
                withPermission { controller.changePause(target, minutes) }
                destination = Destination.Network
                if (sheet != null) hideSheet()
            }

            LaunchedEffect(state.connected, state.connectionRevision) {
                val justConnected = state.connected && (!observedConnected || observedRevision != state.connectionRevision)
                if (justConnected && destination == Destination.Connection) {
                    connected = true
                    destination = Destination.Network
                }
                observedConnected = state.connected
                observedRevision = state.connectionRevision
            }
            LaunchedEffect(state.pause?.id) { if (state.pause != null) celebrate = true }
            LaunchedEffect(deadline) {
                if (deadline > 0L) {
                    delay((deadline - System.currentTimeMillis()).coerceAtLeast(0L) + 1500)
                    controller.refresh()
                }
            }
            LaunchedEffect(celebrate) { if (celebrate) { delay(800); celebrate = false } }
            LaunchedEffect(notice) { if (notice != null) { delay(4000); notice = null } }
            BackHandler(enabled = destination != Destination.Network && sheet == null) {
                destination = if (destination == Destination.Connection) Destination.Settings else Destination.Network
            }

            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                    AnimatedContent(destination, Modifier.widthIn(max = 600.dp).fillMaxSize(),
                        transitionSpec = {
                            if (!motion) EnterTransition.None togetherWith ExitTransition.None
                            else {
                                val sign = (if (targetState.ordinal > initialState.ordinal) 1 else -1) *
                                    (if (direction == LayoutDirection.Rtl) -1 else 1)
                                (slideInHorizontally(tween(240)) { sign * navigationDistance } + fadeIn(tween(240))) togetherWith
                                    (slideOutHorizontally(tween(240)) { -sign * navigationDistance } + fadeOut(tween(160)))
                            }
                        }, label = "Navigation") { screen ->
                        screenState.SaveableStateProvider(screen) {
                            val scroll = rememberScrollState()
                            val pull = rememberPullToRefreshState()
                            val network = screen == Destination.Network
                            val canRefresh = network && !busy && (state.connected || controller.hasRememberedLogin)
                            val screenProgress = progress.takeIf {
                                network || (screen == Destination.Connection && state.operation == NetworkOperation.Connect)
                            }
                            val status = screenProgress ?: notice.takeIf { network }
                            val pauseKey = "$activeTarget/$deadline"
                            var lastPause by rememberSaveable { mutableStateOf(pauseKey) }
                            LaunchedEffect(pauseKey) {
                                if (screen == Destination.Network && lastPause != pauseKey) scroll.scrollTo(0)
                                lastPause = pauseKey
                            }
                            Column(Modifier.fillMaxSize()) {
                                AppHeader(
                                    heading = when (screen) {
                                        Destination.Network -> null
                                        Destination.Settings -> stringResource(R.string.settings)
                                        Destination.Connection -> stringResource(R.string.connection)
                                    },
                                    onBack = { destination = if (screen == Destination.Connection) Destination.Settings else Destination.Network },
                                    onRefresh = if (canRefresh) ::refresh else null,
                                    onSettings = { destination = Destination.Settings },
                                )
                                val refreshGesture = if (network) Modifier.pullToRefresh(
                                    // The bottom pill shows progress while the pull indicator retracts on release.
                                    isRefreshing = false,
                                    state = pull,
                                    enabled = canRefresh,
                                    onRefresh = ::refresh,
                                ) else Modifier
                                Box(Modifier.weight(1f).fillMaxWidth().then(refreshGesture)) {
                                    Column(Modifier.fillMaxSize()
                                        .then(if (network) Modifier.testTag("network_content") else Modifier)
                                        .verticalScroll(scroll)
                                        .padding(start = 22.dp, end = 22.dp, bottom = if (screen == Destination.Settings) 24.dp else 104.dp)) {
                                        state.error?.let { Notice(stringResource(it), Modifier.padding(bottom = 16.dp).testTag("router_error")) }
                                        if (state.stale && state.connected) Notice(stringResource(R.string.stale_status), Modifier.padding(bottom = 16.dp))
                                        when (screen) {
                                            Destination.Network -> when {
                                                state.connected -> NetworkScreen(activeTarget, deadline, names, busy, celebrate,
                                                    onPauseAll = { openComposer("all") },
                                                    onDevice = { selectedTarget = it; sheet = Sheet.Device },
                                                    onResume = { changePause(null, null) },
                                                    onTargets = { sheet = Sheet.Targets })
                                                busy -> NetworkSkeleton()
                                                else -> {
                                                    Notice(stringResource(R.string.same_wifi))
                                                    NetButton(stringResource(R.string.connect_router), { destination = Destination.Connection },
                                                        Modifier.fillMaxWidth().padding(top = 20.dp))
                                                }
                                            }
                                            Destination.Settings -> SettingsScreen(
                                                language, widgetMinutes, address,
                                                onConnection = { connected = false; destination = Destination.Connection },
                                                onLanguage = { sheet = Sheet.Language },
                                                onWidgetDuration = { sheet = Sheet.WidgetDuration },
                                            )
                                            Destination.Connection -> ConnectionScreen(address, connected, busy,
                                                onConnect = { value, remember -> withPermission { controller.connect(value, remember) } },
                                                onEdit = { connected = false }, onNetwork = { destination = Destination.Network })
                                        }
                                    }
                                    if (network) PullToRefreshDefaults.Indicator(
                                        state = pull, isRefreshing = false, modifier = Modifier.align(Alignment.TopCenter),
                                    )
                                    val pillState = remember { MutableTransitionState<Pair<Int, Boolean>?>(null) }
                                    pillState.targetState = status?.let { it to (screenProgress != null) }
                                    val shadowSpace = 24.dp
                                    rememberTransition(pillState, label = "Status pill").AnimatedContent(
                                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp - shadowSpace),
                                        contentAlignment = Alignment.BottomCenter,
                                        contentKey = { it != null },
                                        transitionSpec = {
                                            val enter = if (motion) fadeIn(tween(180)) + slideInVertically(tween(180)) { pillTravel }
                                                else EnterTransition.None
                                            val exit = if (motion) fadeOut(tween(140)) + slideOutVertically(tween(140)) { pillTravel }
                                                else ExitTransition.None
                                            (enter togetherWith exit).using(null)
                                        },
                                    ) { pill ->
                                        if (pill != null) {
                                            val (message, pending) = pill
                                            // Include the elevation shadow inside the layer that fades.
                                            StatusPill(
                                                stringResource(message),
                                                pending = pending,
                                                modifier = Modifier.padding(horizontal = 22.dp, vertical = shadowSpace),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val currentSheet = sheet
            if (currentSheet != null) {
                ModalBottomSheet(onDismissRequest = { sheet = null }, sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.background,
                    scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    dragHandle = null,
                ) {
                    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
                        .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 500f))
                        .padding(start = 22.dp, end = 22.dp, top = 12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Heading(stringResource(when (currentSheet) {
                                Sheet.Device -> R.string.device_details
                                Sheet.Compose -> R.string.pause_duration
                                Sheet.Rename -> R.string.rename_device
                                Sheet.Targets -> R.string.choose_target
                                Sheet.Replace -> R.string.replace_question
                                Sheet.Language -> R.string.app_language
                                Sheet.WidgetDuration -> R.string.default_pause_duration
                            }), Modifier.weight(1f), MaterialTheme.typography.titleLarge)
                            NetIconButton(R.drawable.ic_x, stringResource(R.string.close), ::hideSheet, Modifier.testTag("close_sheet"))
                        }
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 26.dp)) {
                            when (currentSheet) {
                                Sheet.Device -> DeviceDetails(selectedTarget, names,
                                    onPause = { openComposer(selectedTarget) }, onRename = { sheet = Sheet.Rename })
                                Sheet.Compose -> key(selectedTarget) {
                                    PauseComposer(selectedTarget, names, initiallyTimed) { minutes ->
                                        keyboard?.hide()
                                        pendingTarget = selectedTarget
                                        pendingMinutes = minutes
                                        if (activeTarget == selectedTarget) {
                                            notice = R.string.already_paused
                                            hideSheet()
                                        } else if (activeTarget != null) sheet = Sheet.Replace else changePause(selectedTarget, minutes)
                                    }
                                }
                                Sheet.Rename -> RenameDevice(targetName(selectedTarget, names)) { newName ->
                                    controller.rename(selectedTarget, newName)
                                    hideSheet()
                                }
                                Sheet.Targets -> TargetPicker(names, activeTarget, busy, onEveryone = { openComposer("all") },
                                    onDevice = { selectedTarget = it; sheet = Sheet.Device })
                                Sheet.Replace -> ReplacementSheet(
                                    currentName = activeTarget?.let { targetName(it, names) } ?: stringResource(R.string.everyone),
                                    nextName = targetName(pendingTarget ?: selectedTarget, names), minutes = pendingMinutes,
                                    onReplace = { changePause(pendingTarget, pendingMinutes) }, onKeep = ::hideSheet)
                                Sheet.Language -> LanguageSheet(language) { selected ->
                                    language = selected
                                    controller.preferences.edit { putString("language", selected) }
                                    controller.updateWidgets()
                                    hideSheet()
                                }
                                Sheet.WidgetDuration -> WidgetDurationSheet(widgetMinutes) { minutes ->
                                    widgetMinutes = minutes
                                    controller.preferences.edit { putInt("widgetMinutes", minutes) }
                                    controller.updateWidgets()
                                    hideSheet()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppHeader(heading: String?, onBack: () -> Unit, onRefresh: (() -> Unit)?, onSettings: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(
                start = if (heading == null) 18.dp else 8.dp,
                end = 14.dp,
                top = 10.dp,
                bottom = if (heading == null) 14.dp else 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (heading == null) {
                Image(
                    painter = painterResource(R.drawable.ic_brand_mark),
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp).size(24.dp),
                )
                val refreshLabel = stringResource(R.string.refresh_status)
                Text(stringResource(R.string.app_name), Modifier.weight(1f).padding(start = 8.dp).semantics {
                    if (onRefresh != null) customActions = listOf(CustomAccessibilityAction(refreshLabel) {
                        onRefresh()
                        true
                    })
                },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 22.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        letterSpacing = (-0.8).sp))
                NetIconButton(R.drawable.ic_settings, stringResource(R.string.open_settings), onSettings, Modifier.testTag("settings"))
            } else {
                NetIconButton(R.drawable.ic_arrow_left, stringResource(R.string.back), onBack, Modifier.testTag("back"))
                Text(heading, Modifier.padding(start = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            }
        }
        if (heading != null) Divider()
    }
}
