package ovh.verbois.retrohub.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.AppContainer
import ovh.verbois.retrohub.account.AuthState
import ovh.verbois.retrohub.account.QrCameraException
import ovh.verbois.retrohub.account.pairingCodeFromQr
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.action_start
import ovh.verbois.retrohub.resources.qr_camera_permission
import ovh.verbois.retrohub.resources.qr_invalid
import ovh.verbois.retrohub.resources.qr_opening
import ovh.verbois.retrohub.resources.qr_scan
import ovh.verbois.retrohub.resources.welcome_description
import ovh.verbois.retrohub.resources.welcome_title
import ovh.verbois.retrohub.ui.components.AutoFocus
import ovh.verbois.retrohub.ui.components.ControllerTextField
import ovh.verbois.retrohub.ui.components.FilterChip
import ovh.verbois.retrohub.ui.components.GlassButton
import ovh.verbois.retrohub.ui.components.GlassPanel
import ovh.verbois.retrohub.ui.components.LocalConsoleStyle
import ovh.verbois.retrohub.ui.components.MessageBanner
import ovh.verbois.retrohub.ui.components.MessageKind
import ovh.verbois.retrohub.ui.components.PrimaryButton
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette

private enum class Step { WELCOME, SERVER, LOGIN }

/** Formats a pairing code while it is typed: "ABCD-EFGH". */
fun formatPairingCode(input: String): String {
    val raw = input.uppercase().filter { it.isLetterOrDigit() }.take(8)
    return if (raw.length > 4) raw.take(4) + "-" + raw.drop(4) else raw
}

/** First launch and reconnection: server, then pairing code or password. */
@Composable
fun Onboarding(container: AppContainer, state: AuthState.SignedOut) {
    var step by remember { mutableStateOf(if (state.server != null && state.message != null) Step.LOGIN else Step.WELCOME) }
    var server by remember { mutableStateOf(state.server?.removePrefix("https://") ?: "") }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var serverLabel by remember { mutableStateOf<String?>(null) }

    fun checkServer(next: Boolean) {
        checking = true
        error = null
        scope.launch {
            try {
                val status = container.account.checkServer(server)
                serverLabel = "${status.name} ${status.serverVersion}".trim()
                if (next) step = Step.LOGIN
            } catch (e: ApiException) {
                error = e.message
                if (!next) step = Step.SERVER
            } finally {
                checking = false
            }
        }
    }
    LaunchedEffect(Unit) { if (step == Step.LOGIN) checkServer(next = false) }

    Box(
        Modifier.fillMaxSize().onKeyEvent { event ->
            if (step != Step.WELCOME && event.key in listOf(Key.ButtonB, Key.Escape)) {
                if (event.type == KeyEventType.KeyUp) step = if (step == Step.LOGIN) Step.SERVER else Step.WELCOME
                true
            } else {
                false
            }
        }.windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (step == Step.WELCOME) {
                WelcomeScreen { step = Step.SERVER }
                return@BoxWithConstraints
            }
            val wide = maxWidth > maxHeight && maxWidth > 640.dp
            val brand: @Composable (Modifier) -> Unit = { modifier -> Brand(modifier, compact = !wide && step != Step.WELCOME) }
            val form: @Composable () -> Unit = {
                AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "step") { current ->
                    when (current) {
                        Step.WELCOME -> Unit

                        Step.SERVER ->
                            ServerStep(server, {
                                server = it
                                error = null
                            }, checking, error) { checkServer(next = true) }

                        Step.LOGIN ->
                            LoginStep(container, serverLabel ?: server, state.message, onChangeServer = { step = Step.SERVER })
                    }
                }
            }
            if (wide) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    brand(Modifier.weight(1f))
                    Column(
                        Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { form() }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
                ) {
                    brand(Modifier)
                    form()
                }
            }
        }
    }
}

@Composable
fun Logo(size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier.size(
            size,
        ).shadow(
            30.dp,
            CircleShape,
            ambientColor = Palette.Select,
            spotColor = Palette.Select,
        ).clip(CircleShape).background(Brush.linearGradient(listOf(Palette.Accent, Palette.Select))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Lucide.Gamepad2, null, Modifier.size(size * 0.55f), tint = Palette.OnAccent)
    }
}

@Composable
private fun Brand(modifier: Modifier, compact: Boolean) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Logo(if (compact) 64.dp else 112.dp)
        Text("RetroHub", style = if (compact) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge)
        if (!compact) {
            Text(
                stringResource(Res.string.onboarding_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FormCard(content: @Composable () -> Unit) {
    // Landscape keeps the whole card on one screen: tighter padding and gaps.
    val console = LocalConsoleStyle.current
    GlassPanel(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        Column(
            Modifier.background(MaterialTheme.colorScheme.surface).padding(if (console) 18.dp else 22.dp),
            verticalArrangement = Arrangement.spacedBy(if (console) 10.dp else 14.dp),
        ) { content() }
    }
}

@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    val focus = remember { FocusRequester() }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    ) {
        Logo(88.dp)
        Text(
            stringResource(Res.string.welcome_title),
            Modifier.widthIn(max = 480.dp).semantics {
                heading()
            },
            style = MaterialTheme.typography.displayMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.welcome_description),
            Modifier.widthIn(max = 360.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = Palette.TextDim,
            textAlign = TextAlign.Center,
        )
        PrimaryButton(
            stringResource(Res.string.action_start),
            onStart,
            Modifier.widthIn(max = 360.dp).fillMaxWidth().focusRequester(focus),
            icon = Lucide.ChevronRight,
        )
    }
    AutoFocus(focus)
}

@Composable
fun FieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Select,
    unfocusedBorderColor = Palette.Line,
    focusedLabelColor = Palette.Select,
    unfocusedLabelColor = Palette.TextDim,
    focusedContainerColor = Palette.Field,
    unfocusedContainerColor = Palette.Field,
    cursorColor = Palette.Accent,
)

@Composable
private fun ServerStep(server: String, onChange: (String) -> Unit, checking: Boolean, error: String?, onContinue: () -> Unit) {
    val focus = remember { FocusRequester() }
    FormCard {
        Text(stringResource(Res.string.onboarding_your_server), style = MaterialTheme.typography.headlineMedium)
        if (LocalConsoleStyle.current) {
            ControllerTextField(
                server,
                onChange,
                stringResource(Res.string.onboarding_server_address),
                Modifier.fillMaxWidth().focusRequester(focus),
                icon = Lucide.Globe,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                onDone = onContinue,
                tag = "server-field",
            )
        } else {
            Text(
                stringResource(Res.string.onboarding_server_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
            OutlinedTextField(
                server,
                onChange,
                Modifier.fillMaxWidth().focusRequester(focus).testTag("server-field"),
                label = { Text(stringResource(Res.string.onboarding_server_address)) },
                placeholder = { Text(stringResource(Res.string.onboarding_server_placeholder)) },
                leadingIcon = { Icon(Lucide.Globe, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = FieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { onContinue() }),
            )
        }
        error?.let { MessageBanner(it, MessageKind.ERROR, Modifier.fillMaxWidth()) }
        PrimaryButton(
            stringResource(Res.string.action_continue),
            onContinue,
            Modifier.fillMaxWidth(),
            loading = checking,
            enabled = server.isNotBlank(),
            icon = Lucide.ChevronRight,
        )
    }
    AutoFocus(focus)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoginStep(container: AppContainer, server: String, message: String?, onChangeServer: () -> Unit) {
    var withCode by remember { mutableStateOf(true) }
    var codeField by remember { mutableStateOf(TextFieldValue("")) }
    val code = codeField.text
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var device by remember { mutableStateOf(container.settings.settings.value.deviceName.ifBlank { container.platform.defaultDeviceName }) }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val invalidQr = stringResource(Res.string.qr_invalid)
    val cameraDenied = stringResource(Res.string.qr_camera_permission)
    val codeExpired = stringResource(Res.string.onboarding_code_expired)
    val checkServer = stringResource(Res.string.onboarding_check_server)
    fun submit() {
        busy = true
        error = null
        scope.launch {
            try {
                if (withCode) {
                    container.account.signInWithCode(
                        code,
                        device,
                    )
                } else {
                    container.account.signInWithPassword(username, password, device)
                }
                container.settings.updateNow { it.copy(deviceName = device) }
                container.afterSignIn()
            } catch (e: ApiException.Http) {
                error = if (e.status == 400 && withCode) codeExpired else e.message
            } catch (e: ApiException) {
                error = e.message
            } catch (e: IllegalStateException) {
                error = checkServer
                onChangeServer()
            } finally {
                busy = false
            }
        }
    }
    val ready =
        device.isNotBlank() && if (withCode) code.count { it.isLetterOrDigit() } == 8 else username.isNotBlank() && password.isNotBlank()
    FormCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.onboarding_link_phone), style = MaterialTheme.typography.headlineMedium)
                Text(server, style = MaterialTheme.typography.bodySmall)
            }
            GlassButton(stringResource(Res.string.onboarding_change), onChangeServer, height = 38.dp)
        }
        message?.let { MessageBanner(it, MessageKind.WARNING, Modifier.fillMaxWidth()) }
        val console = LocalConsoleStyle.current
        val codeTab = remember { FocusRequester() }
        val passwordTab = remember { FocusRequester() }
        // Up from the first field always returns to the chosen tab, never to "Change".
        val belowTabs = Modifier.focusProperties { up = if (withCode) codeTab else passwordTab }
        val scan: @Composable (Modifier) -> Unit = { modifier ->
            GlassButton(
                if (console) stringResource(Res.string.onboarding_qr_code) else stringResource(if (scanning) Res.string.qr_opening else Res.string.qr_scan),
                {
                    if (!scanning) {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        scope.launch {
                            scanning = true
                            error = null
                            try {
                                container.platform.scanQrCode()?.let { payload ->
                                    val scanned = pairingCodeFromQr(payload)
                                    if (scanned == null) error = invalidQr else codeField = TextFieldValue(scanned, TextRange(scanned.length))
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: QrCameraException) {
                                error = cameraDenied
                            } catch (e: Exception) {
                                error = cameraDenied
                            } finally {
                                scanning = false
                            }
                        }
                    }
                },
                modifier,
                icon = Lucide.Camera,
                enabled = !busy && !scanning,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(stringResource(Res.string.onboarding_pairing_code), withCode, {
                withCode = true
                error = null
            }, Modifier.focusRequester(codeTab))
            FilterChip(stringResource(Res.string.onboarding_password), !withCode, {
                withCode = false
                error = null
            }, Modifier.focusRequester(passwordTab))
            // In landscape the QR scanner sits beside the tabs, so the card fits the screen height.
            if (console && withCode && container.platform.canScanQrCode) scan(Modifier)
        }
        if (withCode) {
            if (!console && container.platform.canScanQrCode) scan(Modifier.fillMaxWidth())
            if (LocalConsoleStyle.current) {
                ControllerTextField(
                    code,
                    { codeField = TextFieldValue(formatPairingCode(it)) },
                    stringResource(Res.string.onboarding_pairing_code),
                    Modifier.fillMaxWidth().focusRequester(focus).then(belowTabs),
                    icon = Lucide.KeyRound,
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.Characters,
                    onDone = { if (ready) submit() },
                    tag = "pairing-code-field",
                )
            } else {
                Text(
                    stringResource(Res.string.onboarding_pairing_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextDim,
                )
                OutlinedTextField(
                    codeField,
                    {
                        // The dash is inserted automatically; the cursor stays at the end of the input.
                        val formatted = formatPairingCode(it.text)
                        codeField = TextFieldValue(formatted, TextRange(formatted.length))
                    },
                    Modifier.fillMaxWidth().focusRequester(focus).testTag("pairing-code-field"),
                    label = { Text(stringResource(Res.string.onboarding_pairing_code)) },
                    placeholder = { Text("ABCD-EFGH") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = FieldColors(),
                    textStyle = MaterialTheme.typography.displaySmall.copy(
                        letterSpacing = 4.sp,
                        color = Palette.Text,
                        textAlign = TextAlign.Center,
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (ready) submit() }),
                )
            }
        } else if (LocalConsoleStyle.current) {
            ControllerTextField(
                username,
                {
                    username = it
                },
                stringResource(Res.string.onboarding_account_name),
                Modifier.fillMaxWidth().focusRequester(
                    focus,
                ).then(belowTabs),
                icon = Lucide.User,
                imeAction = ImeAction.Next,
                tag = "username-field",
            )
            ControllerTextField(
                password,
                { password = it },
                stringResource(Res.string.onboarding_password),
                Modifier.fillMaxWidth(),
                icon = Lucide.KeyRound,
                password = true,
                onDone = { if (ready) submit() },
                tag = "password-field",
            )
        } else {
            OutlinedTextField(
                username,
                { username = it },
                Modifier.fillMaxWidth().focusRequester(focus).testTag("username-field"),
                label = { Text(stringResource(Res.string.onboarding_account_name)) },
                leadingIcon = { Icon(Lucide.User, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = FieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
            )
            OutlinedTextField(
                password,
                { password = it },
                Modifier.fillMaxWidth().testTag("password-field"),
                label = { Text(stringResource(Res.string.onboarding_password)) },
                leadingIcon = { Icon(Lucide.KeyRound, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = FieldColors(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ready) submit() }),
            )
        }
        if (LocalConsoleStyle.current) {
            ControllerTextField(device, {
                device = it.take(80)
            }, stringResource(Res.string.onboarding_device_name), Modifier.fillMaxWidth(), icon = Lucide.Smartphone, tag = "device-name-field")
        } else {
            OutlinedTextField(
                device,
                { device = it.take(80) },
                Modifier.fillMaxWidth().testTag("device-name-field"),
                label = { Text(stringResource(Res.string.onboarding_device_name)) },
                leadingIcon = { Icon(Lucide.Smartphone, null) },
                supportingText = { Text(stringResource(Res.string.onboarding_device_name_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = FieldColors(),
            )
        }
        error?.let { MessageBanner(it, MessageKind.ERROR, Modifier.fillMaxWidth()) }
        PrimaryButton(stringResource(Res.string.onboarding_link_device), {
            submit()
        }, Modifier.fillMaxWidth(), loading = busy, enabled = ready, icon = Lucide.Link)
    }
    AutoFocus(focus)
}
