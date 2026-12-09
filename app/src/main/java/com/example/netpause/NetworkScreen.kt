package com.example.netpause

import android.text.format.DateFormat
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.netpause.theme.Deep
import com.example.netpause.theme.HeroInk
import com.example.netpause.theme.Lime
import com.example.netpause.theme.OnLime
import kotlinx.coroutines.delay
import java.util.Date

private val DeviceRowMinHeight = 72.dp
private val DeviceIconTileSize = 50.dp

@Composable
internal fun NetworkScreen(
    activeTarget: String?, deadline: Long, names: Map<String, String>, busy: Boolean,
    onPauseAll: () -> Unit, onDevice: (String) -> Unit,
) {
    val motion = LocalMotionEnabled.current
    AnimatedContent(activeTarget to deadline, transitionSpec = {
        if (motion) (fadeIn(tween(300)) + slideInVertically(tween(300)) { 24 }) togetherWith fadeOut(tween(150))
        else EnterTransition.None togetherWith ExitTransition.None
    }, label = "Pause state") { (target, end) ->
        if (target == null) IdleNetwork(names, busy, onPauseAll, onDevice)
        else ActivePause(target, end, names)
    }
}

@Composable
internal fun NetworkSkeleton() {
    val placeholder = MaterialTheme.colorScheme.surfaceContainerLow
    val pulse = if (LocalMotionEnabled.current) {
        rememberInfiniteTransition(label = "Skeleton pulse").animateColor(
            initialValue = placeholder,
            targetValue = MaterialTheme.colorScheme.outlineVariant,
            animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
            label = "Placeholder color",
        )
    } else null

    fun Modifier.placeholderShape(radius: Dp) = drawBehind {
        drawRoundRect(pulse?.value ?: placeholder, cornerRadius = CornerRadius(radius.toPx()))
    }

    Column(Modifier.fillMaxWidth().testTag("network_skeleton")) {
        Spacer(Modifier.fillMaxWidth().height(214.dp).placeholderShape(16.dp))
        Spacer(Modifier.height(24.dp))
        Heading(
            stringResource(R.string.connected_devices),
            Modifier.padding(bottom = 8.dp),
            MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 26.sp),
        )
        repeat(3) { index ->
            Row(
                Modifier.fillMaxWidth().height(DeviceRowMinHeight),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.size(DeviceIconTileSize).placeholderShape(13.dp))
                Spacer(Modifier.fillMaxWidth(0.56f).height(14.dp).placeholderShape(7.dp))
            }
            if (index < 2) Divider()
        }
    }
}

@Composable
private fun IdleNetwork(names: Map<String, String>, busy: Boolean, onPauseAll: () -> Unit, onDevice: (String) -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column {
        Entrance {
            Surface(
                color = Deep,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.matchParentSize().padding(bottom = 18.dp),
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.48f)
                                .fillMaxHeight()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colorStops = if (rtl) arrayOf(
                                                0.0f to Color.Black,
                                                0.77f to Color.Black,
                                                1.0f to Color.Transparent,
                                            ) else arrayOf(
                                                0.0f to Color.Transparent,
                                                0.23f to Color.Black,
                                                1.0f to Color.Black,
                                            ),
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.Black,
                                                0.82f to Color.Black,
                                                1.0f to Color.Transparent,
                                            ),
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                },
                        ) {
                            Image(
                                painter = painterResource(R.drawable.hero_router_art),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { scaleX = if (rtl) -1f else 1f },
                            )
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(start = 17.dp, end = 17.dp, top = 18.dp, bottom = 15.dp)) {
                        Text(
                            text = stringResource(R.string.no_active_pause),
                            modifier = Modifier
                                .fillMaxWidth(0.56f)
                                .heightIn(min = 116.dp)
                                .wrapContentHeight(Alignment.CenterVertically)
                                .semantics { heading() },
                            color = HeroInk,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 30.sp,
                                lineHeight = if (rtl) 38.sp else 34.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = if (rtl) 0.sp else (-0.8).sp,
                            ),
                        )
                        val interaction = remember { MutableInteractionSource() }
                        Button(
                            onClick = onPauseAll,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 13.dp)
                                .heightIn(min = 52.dp)
                                .testTag("pause_all")
                                .pressMotion(interaction),
                            enabled = !busy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Lime,
                                contentColor = OnLime,
                                disabledContainerColor = lerp(Deep, Lime, 0.52f),
                                disabledContentColor = OnLime,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            interactionSource = interaction,
                        ) {
                            NetIcon(R.drawable.ic_pause, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.pause_all_devices),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        DeviceList(names, busy, onDevice)
    }
}

@Composable
private fun DeviceList(names: Map<String, String>, busy: Boolean, onDevice: (String) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading(
                stringResource(R.string.connected_devices),
                Modifier.weight(1f),
                MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 26.sp),
            )
            Text(
                pluralStringResource(R.plurals.device_count, LocalDevices.current.size, LocalDevices.current.size),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LocalDevices.current.forEachIndexed { index, device ->
            val name = names[device.id] ?: device.name
            Entrance(index + 1) {
                Row(Modifier.fillMaxWidth().heightIn(min = DeviceRowMinHeight).testTag("device_${device.id}")
                    .clickable(enabled = !busy, role = Role.Button, onClickLabel = stringResource(R.string.device_options, name)) {
                        onDevice(device.id)
                    }.padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(DeviceIconTileSize)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                            NetIcon(device.icon, Modifier.size(24.dp))
                        }
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                        if (device.isThisPhone) {
                            Text(stringResource(R.string.you), Modifier.padding(start = 4.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp), color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                        NetIcon(R.drawable.ic_chevron_right, Modifier.padding(horizontal = 8.dp))
                    }
                }
            }
            if (index < LocalDevices.current.lastIndex) Divider()
        }
    }
}

@Composable
private fun ActivePause(target: String, deadline: Long, names: Map<String, String>) {
    val name = targetName(target, names).takeUnless { it == target } ?: stringResource(R.string.selected_device)
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val topSpace = (windowHeight - 570.dp).coerceIn(24.dp, 166.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = topSpace)) {
        Heading(stringResource(R.string.internet_paused),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 42.sp, lineHeight = 49.sp, textAlign = TextAlign.Center))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            NetIcon(targetIcon(target))
            Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp), textAlign = TextAlign.Center)
        }
        if (deadline > 0L) {
            Spacer(Modifier.height(32.dp))
            Countdown(deadline)
        } else {
            SmallText(stringResource(R.string.until_you_resume), Modifier.padding(top = 18.dp))
        }
    }
}

@Composable
private fun Countdown(deadline: Long) {
    val seconds by produceState(((deadline - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L), deadline) {
        while (true) {
            value = ((deadline - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    BasicText(String.format(locale, "%d:%02d", seconds / 60L, seconds % 60L), Modifier.fillMaxWidth().testTag("countdown"),
        style = MaterialTheme.typography.headlineLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = TextUnit.Unspecified,
            fontWeight = FontWeight.Bold, letterSpacing = (-3).sp, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr,
            textAlign = TextAlign.Center), maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 108.sp))
    val endTime = remember(deadline, locale) {
        DateFormat.getTimeFormat(context).format(Date(deadline))
    }
    Text(stringResource(R.string.remaining_until, endTime), Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
internal fun ConfirmationIcon(icon: Int, celebrate: Boolean) {
    val scale = remember { Animatable(1f) }
    val ring = remember { Animatable(1f) }
    val motion = LocalMotionEnabled.current
    LaunchedEffect(celebrate, motion) {
        if (celebrate && motion) {
            scale.snapTo(0.88f)
            scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 600f))
        } else scale.snapTo(1f)
    }
    LaunchedEffect(celebrate, motion) {
        if (celebrate && motion) { ring.snapTo(0f); ring.animateTo(1f, tween(650)) }
        else ring.snapTo(1f)
    }
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.padding(top = 28.dp, bottom = 20.dp).size(68.dp)
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .drawBehind {
            drawCircle(accent.copy(alpha = (1f - ring.value) * 0.3f),
                radius = size.minDimension / 2 + 24.dp.toPx() * ring.value, style = Stroke(2.dp.toPx()))
        }.background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides accent) { NetIcon(icon, Modifier.size(28.dp)) }
    }
}
