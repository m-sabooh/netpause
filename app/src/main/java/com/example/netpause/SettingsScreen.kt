package com.example.netpause

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val languageOptions = listOf(
    "system" to R.string.follow_phone,
    "en" to R.string.english,
    "ar" to R.string.arabic,
)

@Composable
internal fun SettingsScreen(
    language: String,
    widgetMinutes: Int,
    address: String,
    onConnection: () -> Unit,
    onLanguage: () -> Unit,
    onWidgetDuration: () -> Unit,
) {
    val languageLabel = languageOptions.firstOrNull { (value, _) -> value == language }?.second
        ?: R.string.follow_phone
    Column(Modifier.padding(top = 20.dp).testTag("settings_screen")) {
        SettingsHeading(R.string.router_section)
        SettingsRow(
            title = stringResource(R.string.router_model_name),
            summary = address,
            modifier = Modifier.testTag("edit_connection"),
            onClick = onConnection,
        )
        Divider()
        SettingsHeading(R.string.app_language, Modifier.padding(top = 20.dp))
        SettingsRow(
            title = stringResource(languageLabel),
            modifier = Modifier.testTag("language_picker"),
            onClick = onLanguage,
        )
        Divider()
        SettingsHeading(R.string.home_screen_widget, Modifier.padding(top = 20.dp))
        SettingsRow(
            title = stringResource(R.string.default_pause_duration),
            summary = pluralStringResource(R.plurals.widget_duration_minutes, widgetMinutes, widgetMinutes),
            modifier = Modifier.testTag("widget_duration"),
            onClick = onWidgetDuration,
        )
    }
}

@Composable
private fun SettingsHeading(@StringRes label: Int, modifier: Modifier = Modifier) {
    Heading(
        stringResource(label),
        modifier.padding(bottom = 4.dp),
        MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    )
}

@Composable
private fun SettingsRow(title: String, modifier: Modifier, summary: String? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) SmallText(summary)
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            NetIcon(R.drawable.ic_chevron_right, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun LanguageSheet(language: String, onSelect: (String) -> Unit) {
    Column(Modifier.padding(top = 8.dp).selectableGroup()) {
        languageOptions.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("language_$value")
                    .selectable(selected = value == language, role = Role.RadioButton, onClick = { onSelect(value) })
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == language, onClick = null)
                Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
internal fun WidgetDurationSheet(widgetMinutes: Int, onSave: (Int) -> Unit) {
    var minutes by rememberSaveable { mutableStateOf(widgetMinutes.toString()) }
    var error by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    fun save() {
        val value = minutes.toIntOrNull()
        if (value == null || value < 1) {
            error = true
        } else {
            keyboard?.hide()
            onSave(value)
        }
    }
    Column(Modifier.padding(top = 12.dp)) {
        OutlinedTextField(
            value = minutes,
            onValueChange = { minutes = it; error = false },
            modifier = Modifier.fillMaxWidth().testTag("widget_minutes"),
            label = { Text(stringResource(R.string.minutes)) },
            singleLine = true,
            isError = error,
            supportingText = if (error) ({ Text(stringResource(R.string.invalid_minutes)) }) else null,
            shape = RoundedCornerShape(12.dp),
            colors = fieldColors(),
            textStyle = MaterialTheme.typography.bodyLarge,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
        NetButton(
            stringResource(R.string.save_duration),
            ::save,
            Modifier.fillMaxWidth().padding(top = 16.dp).testTag("save_default"),
        )
    }
}

@Composable
internal fun ConnectionScreen(address: String, connected: Boolean, busy: Boolean,
    onConnect: (RouterCredentials, Boolean) -> Unit, onEdit: () -> Unit, onNetwork: () -> Unit) {
    var draftAddress by rememberSaveable(address) { mutableStateOf(address) }
    // Credentials stay out of saved instance state.
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var rememberCredentials by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf(false) }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun connect() {
        if (busy) return
        if (draftAddress.isBlank() || username.isBlank() || password.isBlank()) error = true else {
            keyboard?.hide()
            focus.clearFocus()
            onConnect(RouterCredentials(draftAddress.trim(), username.trim(), password), rememberCredentials)
        }
    }
    Column(Modifier.padding(top = 10.dp).testTag("connection_screen")) {
        if (connected) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ConfirmationIcon(R.drawable.ic_check, true)
                Heading(
                    stringResource(R.string.connection_ready),
                    style = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                )
                NetButton(stringResource(R.string.go_to_network), onNetwork, Modifier.fillMaxWidth().padding(top = 24.dp).testTag("go_network"))
                NetButton(stringResource(R.string.edit_connection), onEdit, Modifier.fillMaxWidth().padding(top = 12.dp), secondary = true)
            }
        } else {
            SmallText(stringResource(R.string.login_note), Modifier.padding(top = 8.dp, bottom = 16.dp))
            OutlinedTextField(draftAddress, { draftAddress = it; error = false }, Modifier.fillMaxWidth().testTag("router_address"),
                label = { Text(stringResource(R.string.router_address)) }, singleLine = true, enabled = !busy,
                shape = RoundedCornerShape(12.dp), colors = fieldColors(), isError = error && draftAddress.isBlank(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { usernameFocus.requestFocus() }))
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(username, { username = it; error = false }, Modifier.fillMaxWidth().focusRequester(usernameFocus).testTag("username"),
                label = { Text(stringResource(R.string.username)) },
                singleLine = true, enabled = !busy, isError = error && username.isBlank(), shape = RoundedCornerShape(12.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }))
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(password, { password = it; error = false }, Modifier.fillMaxWidth().focusRequester(passwordFocus).testTag("password"),
                label = { Text(stringResource(R.string.password)) },
                singleLine = true, enabled = !busy, isError = error && password.isBlank(), shape = RoundedCornerShape(12.dp), colors = fieldColors(),
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    NetIconButton(R.drawable.ic_eye, stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                        { showPassword = !showPassword })
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { connect() }))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)
                .toggleable(rememberCredentials, enabled = !busy, role = Role.Checkbox, onValueChange = { rememberCredentials = it }),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rememberCredentials, null, enabled = !busy)
                Text(stringResource(R.string.remember_credentials), style = MaterialTheme.typography.bodyMedium)
            }
            if (error) Text(stringResource(R.string.connection_required), Modifier.padding(bottom = 12.dp).testTag("connection_error"),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            NetButton(stringResource(R.string.connect_router), ::connect, Modifier.fillMaxWidth().testTag("connect"), icon = R.drawable.ic_router, enabled = !busy)
            SmallText(stringResource(R.string.connection_security), Modifier.padding(top = 12.dp))
        }
    }
}
