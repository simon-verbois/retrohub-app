package ovh.verbois.retrohub.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.onboarding.FieldColors
import ovh.verbois.retrohub.ui.theme.Palette

/** One field of a dialog form. */
data class DialogField(val label: String, val initial: String = "", val secret: Boolean = false, val digits: Boolean = false, val singleLine: Boolean = true)

/**
 * Dialog with fields (parental code, password, cheat code…). [onConfirm] receives the values and
 * returns an error message to show, or null when all is well.
 */
@Composable
fun FormDialog(title: String, text: String?, fields: List<DialogField>, confirm: String, onConfirm: suspend (List<String>) -> String?, onDismiss: () -> Unit) {
    val values = remember { fields.map { mutableStateOf(it.initial) } }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var submit by remember { mutableStateOf(0) }
    val first = remember { FocusRequester() }
    LaunchedEffect(submit) {
        if (submit == 0) return@LaunchedEffect
        busy = true
        error = onConfirm(values.map { it.value })
        busy = false
    }
    ModalPanel(
        title,
        onDismiss,
        footer = {
            ActionButtons(
                confirm,
                { if (!busy) submit++ },
                secondary = stringResource(Res.string.components_cancel),
                onSecondary = onDismiss,
                loading = busy,
            )
        },
    ) {
        text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim) }
        fields.forEachIndexed { index, field ->
            OutlinedTextField(
                values[index].value,
                { values[index].value = if (field.digits) it.filter(Char::isDigit).take(8) else it },
                Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier),
                label = { Text(field.label) },
                singleLine = field.singleLine,
                visualTransformation = if (field.secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions =
                KeyboardOptions(
                    keyboardType =
                    when {
                        field.digits -> KeyboardType.NumberPassword
                        field.secret -> KeyboardType.Password
                        else -> KeyboardType.Text
                    },
                    imeAction = if (index == fields.lastIndex) ImeAction.Done else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onDone = { if (!busy) submit++ }),
                colors = FieldColors(),
            )
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Danger) }
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        runCatching { first.requestFocus() }
    }
}

/** Asks for the parental code; [onUnlocked] is called when it is right. */
@Composable
fun PinDialog(hash: String, reason: String, onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    FormDialog(
        stringResource(Res.string.components_pin_title),
        reason,
        listOf(DialogField(stringResource(Res.string.components_pin_field), secret = true, digits = true)),
        stringResource(Res.string.components_pin_unlock),
        onConfirm = { (pin) ->
            if (ovh.verbois.retrohub.core.Pin.matches(pin, hash)) {
                onUnlocked()
                null
            } else {
                getString(Res.string.components_pin_wrong)
            }
        },
        onDismiss = onDismiss,
    )
}
