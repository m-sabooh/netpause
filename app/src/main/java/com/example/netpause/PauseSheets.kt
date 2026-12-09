package com.example.netpause

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.BidiFormatter
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

@Composable
internal fun DeviceDetails(target: String, names: Map<String, String>, onPause: () -> Unit, onRename: () -> Unit) {
    val device = LocalDevices.current.find { it.id == target }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
            NetIcon(targetIcon(target), Modifier.size(40.dp))
        }
        Column(Modifier.weight(1f)) {
            Heading(targetName(target, names), style = MaterialTheme.typography.titleLarge.copy(fontSize = 28.sp, lineHeight = 34.sp))
            if (device?.isThisPhone == true) Text(stringResource(R.string.this_phone),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (device != null && device.ip.isNotBlank()) {
        Divider()
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.ip_address), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(device.ip, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr))
        }
        Divider()
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("rename")
        .clickable(role = Role.Button, onClick = onRename).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.rename_device), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        NetIcon(R.drawable.ic_chevron_right)
    }
    NetButton(stringResource(R.string.choose_duration), onPause,
        Modifier.fillMaxWidth().padding(top = 42.dp).testTag("device_pause"), largeLabel = true)
}

private enum class PauseChoice(val minutes: Int? = null) {
    TenMinutes(10), TwentyMinutes(20), Custom, UntilResumed,
}

@Composable
internal fun PauseComposer(target: String, names: Map<String, String>, onConfirm: (Int?) -> Unit) {
    var choice by rememberSaveable { mutableStateOf(PauseChoice.TwentyMinutes) }
    var customMinutes by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }
    val devices = LocalDevices.current
    val thisPhone = devices.any { it.id == target && it.isThisPhone }
    val allDevices = target == "all"
    val keyboard = LocalSoftwareKeyboardController.current
    val motion = LocalMotionEnabled.current
    val minutes = if (choice == PauseChoice.Custom) customMinutes.toIntOrNull()?.takeIf { it > 0 } else choice.minutes
    fun select(next: PauseChoice) {
        if (choice == PauseChoice.Custom && next != choice) keyboard?.hide()
        choice = next
        error = false
    }

    Heading(stringResource(R.string.pause_duration), Modifier.padding(top = 8.dp),
        MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp, lineHeight = 40.sp))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NetIcon(targetIcon(target))
        val name = targetName(target, names)
        val subtitle = when {
            thisPhone -> stringResource(R.string.this_phone)
            allDevices -> pluralStringResource(R.plurals.device_count, devices.size, devices.size)
            else -> null
        }
        val targetText = if (subtitle == null) name else {
            val formatter = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
            stringResource(R.string.pause_target_summary, formatter.unicodeWrap(name), subtitle)
        }
        Text(targetText, style = MaterialTheme.typography.bodyLarge)
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(PauseChoice.TenMinutes to R.string.ten_minutes, PauseChoice.TwentyMinutes to R.string.twenty_minutes)
                .forEach { (preset, label) ->
                    val selected = choice == preset
                    DurationOption(selected, { select(preset) }, Modifier.weight(1f).testTag("preset_${preset.minutes}")) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(stringResource(label), Modifier.align(Alignment.Center).padding(horizontal = 18.dp),
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp),
                                textAlign = TextAlign.Center)
                            if (selected) {
                                Surface(Modifier.align(Alignment.TopEnd), shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                                    NetIcon(R.drawable.ic_check, Modifier.size(18.dp).padding(2.dp))
                                }
                            }
                        }
                    }
                }
        }
        listOf(PauseChoice.Custom to R.string.custom_duration, PauseChoice.UntilResumed to R.string.until_i_resume)
            .forEach { (option, label) ->
                val selected = choice == option
                val tag = if (option == PauseChoice.Custom) "mode_custom" else "mode_indefinite"
                DurationOption(selected, { select(option) }, Modifier.fillMaxWidth().testTag(tag)) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        RadioButton(selected = selected, onClick = null,
                            colors = RadioButtonDefaults.colors(unselectedColor = MaterialTheme.colorScheme.onSurface))
                    }
                }
            }
    }
    AnimatedVisibility(choice == PauseChoice.Custom,
        enter = if (motion) expandVertically(spring(stiffness = 500f)) + fadeIn(tween(180)) else EnterTransition.None,
        exit = if (motion) shrinkVertically(tween(200)) + fadeOut(tween(120)) else ExitTransition.None,
    ) {
        Column(Modifier.padding(top = 14.dp)) {
            DurationField(customMinutes, { customMinutes = it; error = false }, stringResource(R.string.minutes), "pause_minutes", error)
            if (error) Text(stringResource(R.string.invalid_minutes), Modifier.padding(top = 8.dp).testTag("minutes_error"),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (thisPhone || allDevices) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NetIcon(R.drawable.ic_info)
            Text(stringResource(R.string.pause_phone_note), style = MaterialTheme.typography.bodyLarge)
        }
    }
    val confirmLabel = if (minutes == null) stringResource(R.string.pause_internet) else {
        val locale = LocalResources.current.configuration.locales[0]
        val numberFormat = remember(locale) {
            val symbols = DecimalFormatSymbols.getInstance(locale)
            if (locale.language == "ar") symbols.zeroDigit = '٠'
            DecimalFormat("0", symbols)
        }
        pluralStringResource(R.plurals.pause_for_minutes, minutes, numberFormat.format(minutes))
    }
    NetButton(confirmLabel, {
        if (choice == PauseChoice.Custom && minutes == null) error = true else onConfirm(minutes)
    }, Modifier.fillMaxWidth().padding(top = 20.dp).testTag("confirm_pause"), largeLabel = true)
}

@Composable
private fun DurationOption(selected: Boolean, onClick: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(selected = selected, onClick = onClick, modifier = modifier.semantics { role = Role.RadioButton },
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.surfaceContainerLow else colors.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
        content = content)
}

@Composable
internal fun RenameDevice(currentName: String, onSave: (String) -> Unit) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }
    var error by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    fun save() {
        if (name.isBlank()) error = true else { keyboard?.hide(); onSave(name.trim()) }
    }
    Column(Modifier.padding(top = 16.dp)) {
        OutlinedTextField(name, { if (it.length <= 80) name = it; error = false }, Modifier.fillMaxWidth().testTag("device_name"),
            label = { Text(stringResource(R.string.device_name)) }, shape = RoundedCornerShape(12.dp), colors = fieldColors(),
            isError = error, singleLine = true,
            supportingText = if (error) ({ Text(stringResource(R.string.name_required)) }) else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }))
        SmallText(stringResource(R.string.name_local_note), Modifier.padding(top = 12.dp))
        NetButton(stringResource(R.string.save_name), ::save, Modifier.fillMaxWidth().padding(top = 24.dp).testTag("save_name"))
    }
}

@Composable
internal fun ReplacementSheet(currentName: String, nextName: String, minutes: Int?, onReplace: () -> Unit, onKeep: () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(bottom = 16.dp)) {
            InfoRow(stringResource(R.string.current), currentName)
            Divider()
            InfoRow(stringResource(R.string.new_target), nextName)
            Divider()
            InfoRow(stringResource(R.string.duration), if (minutes == null) stringResource(R.string.until_resumed)
                else stringResource(R.string.for_minutes, minutes))
            Divider()
        }
        SmallText(stringResource(R.string.replace_note))
        NetButton(stringResource(R.string.replace_pause), onReplace, Modifier.fillMaxWidth().padding(top = 22.dp).testTag("replace_pause"))
        NetButton(stringResource(R.string.keep_pause), onKeep, Modifier.fillMaxWidth().padding(top = 9.dp).testTag("keep_pause"), secondary = true)
    }
}
