package com.example.netpause

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.netpause.theme.FieldSurface

@Composable
internal fun SettingsScreen(
    language: String,
    onLanguage: (String) -> Unit,
    widgetMinutes: Int,
    onSaveDefault: (Int) -> Unit,
    address: String,
    rememberedLogin: Boolean,
    onConnection: () -> Unit,
    onLocalNetworkAccess: () -> Unit,
) {
    var languageMenu by remember { mutableStateOf(false) }
    var minutes by rememberSaveable(widgetMinutes) { mutableStateOf(widgetMinutes.toString()) }
    var error by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val defaultDurationLabel = stringResource(R.string.default_pause_duration)
    fun saveDefault() {
        val value = minutes.toIntOrNull()
        if (value == null || value < 1) error = true else {
            keyboard?.hide()
            onSaveDefault(value)
            saved = true
        }
    }
    Column(Modifier.padding(top = 20.dp).testTag("settings_screen")) {
        Text(
            text = stringResource(R.string.router_section),
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 65.dp)
                .testTag("edit_connection")
                .clickable(role = Role.Button, onClick = onConnection)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    NetIcon(R.drawable.ic_router, Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.router_model_name),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Ltr,
                    ),
                )
                Text(
                    text = address,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                )
            }
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                NetIcon(R.drawable.ic_chevron_right, Modifier.size(16.dp))
            }
        }
        Divider()
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.remembered_login),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(if (rememberedLogin) R.string.status_on else R.string.status_off),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            )
        }
        Divider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("local_network_access")
                .clickable(role = Role.Button, onClick = onLocalNetworkAccess)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.local_network_access),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                NetIcon(R.drawable.ic_chevron_right, Modifier.size(16.dp))
            }
        }
        Divider()

        Spacer(Modifier.height(17.dp))
        Text(
            text = stringResource(R.string.app_language),
            modifier = Modifier.padding(bottom = 6.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        )
        Box(Modifier.fillMaxWidth()) {
            Surface(
                color = FieldSurface,
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .testTag("language_picker")
                    .clickable(role = Role.DropdownList) { languageMenu = true },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(when (language) {
                            "ar" -> R.string.arabic
                            "en" -> R.string.english
                            else -> R.string.follow_phone
                        }),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                        NetIcon(R.drawable.ic_chevron_down, Modifier.size(17.dp))
                    }
                }
            }
            DropdownMenu(languageMenu, { languageMenu = false }) {
                listOf("system" to R.string.follow_phone, "en" to R.string.english, "ar" to R.string.arabic).forEach { (value, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        onClick = {
                            languageMenu = false
                            onLanguage(value)
                        },
                        modifier = Modifier.testTag("language_$value"),
                        trailingIcon = if (language == value) ({ NetIcon(R.drawable.ic_check) }) else null,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.home_screen_widget),
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
        )
        Text(
            text = defaultDurationLabel,
            modifier = Modifier.padding(top = 11.dp, bottom = 6.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { minutes = it; error = false; saved = false },
                modifier = Modifier
                    .width(100.dp)
                    .testTag("widget_minutes")
                    .semantics { contentDescription = defaultDurationLabel },
                singleLine = true,
                isError = error,
                shape = RoundedCornerShape(9.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    textDirection = TextDirection.Ltr,
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveDefault() }),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = FieldSurface,
                    focusedContainerColor = FieldSurface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    errorBorderColor = MaterialTheme.colorScheme.error,
                ),
            )
            Text(stringResource(R.string.minutes_inline), style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            text = stringResource(R.string.widget_default_help),
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp, lineHeight = 19.sp),
        )
        if (error) {
            Text(
                text = stringResource(R.string.invalid_minutes),
                modifier = Modifier.padding(top = 7.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        val saveInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = ::saveDefault,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .heightIn(min = 48.dp)
                .testTag("save_default")
                .pressMotion(saveInteraction),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            interactionSource = saveInteraction,
        ) {
            Text(
                text = stringResource(R.string.save_settings),
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
        }
        if (saved) SmallText(stringResource(R.string.saved), Modifier.padding(top = 8.dp).testTag("default_saved"))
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
                Heading(stringResource(R.string.connection_ready), Modifier.padding(bottom = 10.dp),
                    MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center))
                SmallText(stringResource(R.string.devices_ready))
                NetButton(stringResource(R.string.go_to_network), onNetwork, Modifier.fillMaxWidth().padding(top = 28.dp).testTag("go_network"))
                NetButton(stringResource(R.string.edit_connection), onEdit, Modifier.fillMaxWidth().padding(top = 12.dp), secondary = true)
                SmallText(stringResource(R.string.preview_note), Modifier.padding(top = 24.dp))
            }
        } else {
            Heading(stringResource(R.string.connect_router_title), Modifier.padding(bottom = 10.dp))
            SmallText(stringResource(R.string.login_note))
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(draftAddress, { draftAddress = it; error = false }, Modifier.fillMaxWidth().testTag("router_address"),
                label = { Text(stringResource(R.string.router_address)) }, singleLine = true, enabled = !busy,
                shape = RoundedCornerShape(12.dp), colors = fieldColors(), isError = error && draftAddress.isBlank(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { usernameFocus.requestFocus() }))
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(username, { username = it; error = false }, Modifier.fillMaxWidth().focusRequester(usernameFocus).testTag("username"),
                label = { Text(stringResource(R.string.username)) }, placeholder = { Text(stringResource(R.string.username_placeholder)) },
                singleLine = true, enabled = !busy, isError = error && username.isBlank(), shape = RoundedCornerShape(12.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }))
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(password, { password = it; error = false }, Modifier.fillMaxWidth().focusRequester(passwordFocus).testTag("password"),
                label = { Text(stringResource(R.string.password)) }, placeholder = { Text(stringResource(R.string.password_placeholder)) },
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
            if (busy) Notice(stringResource(R.string.checking_description), Modifier.padding(bottom = 12.dp), title = stringResource(R.string.checking))
            NetButton(stringResource(R.string.connect_router), ::connect, Modifier.fillMaxWidth().testTag("connect"), icon = R.drawable.ic_router, enabled = !busy)
            Notice(stringResource(R.string.same_wifi) + "\n" + stringResource(R.string.router_model), modifier = Modifier.padding(top = 18.dp))
            SmallText(stringResource(R.string.credentials_demo), Modifier.padding(top = 12.dp))
        }
    }
}
