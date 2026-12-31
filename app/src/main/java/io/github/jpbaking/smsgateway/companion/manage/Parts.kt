package io.github.jpbaking.smsgateway.companion.manage

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.jpbaking.smsgateway.companion.api.AdminClient
import io.github.jpbaking.smsgateway.design.FittingText
import io.github.jpbaking.smsgateway.design.NumberStyle
import io.github.jpbaking.smsgateway.design.SwitchRow
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.inset
import io.github.jpbaking.smsgateway.design.symbolSize

/** What has to be answered or read before anything else. */
@Composable
internal fun Dialogs(remote: Remote) {
    remote.question?.let { question ->
        AlertDialog(
            onDismissRequest = { remote.question = null },
            title = { Text(question.title) },
            text = { Text(question.text) },
            confirmButton = {
                TextButton(onClick = {
                    remote.question = null
                    question.change()
                }) { Text(question.yes, color = if (question.danger) MaterialTheme.colorScheme.error else Color.Unspecified) }
            },
            dismissButton = { TextButton(onClick = { remote.question = null }) { Text("Cancel") } },
        )
    }
    remote.once?.let { once ->
        val context = LocalContext.current
        AlertDialog(
            // Only the button closes it, so that a stray tap doesn't lose it.
            onDismissRequest = {},
            // Not in screenshots, nor in the overview of recent apps.
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(once.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(once.advice)
                    SelectionContainer { Text(once.secret, fontFamily = FontFamily.Monospace) }
                    Button(onClick = { copy(context, once.title, once.secret, secret = true) }) { Text("Copy") }
                }
            },
            confirmButton = { TextButton(onClick = { remote.once = null }) { Text("Done") } },
        )
    }
    remote.refusal?.let { why ->
        AlertDialog(
            onDismissRequest = { remote.refusal = null },
            title = { Text("That didn't work") },
            text = { Text(why) },
            confirmButton = { TextButton(onClick = { remote.refusal = null }) { Text("OK") } },
        )
    }
}

/** On Android 13 and newer, the preview hides a [secret]. */
internal fun copy(context: Context, label: String, text: String, secret: Boolean = false) {
    val clip = ClipData.newPlainText(label, text)
    if (secret && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    // Android 13 and newer say it themselves.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

/** A setting that is on or off. It takes effect at once. [name] is what the admin API calls it. */
@Composable
internal fun SettingSwitch(remote: Remote, symbol: Symbol, label: String, name: String, on: Boolean, detail: String? = null) =
    SwitchRow(label, remote.stands(name, on), { to -> remote.switch(name, to) { change(name to to) } }, detail, symbol = symbol)

/**
 * A setting that somebody types. It's only saved with its button, which is there once something has changed. What was typed stays
 * if the phone doesn't take it.
 */
@Composable
internal fun SettingField(
    remote: Remote, label: String, value: String, detail: String? = null, number: Boolean = false, placeholder: String? = null, save: (String) -> Unit,
) {
    // A new value from the phone starts over.
    var text by rememberSaveable(value) { mutableStateOf(value) }
    val changed = text.trim() != value && (!number || text.isNotEmpty())
    fun done() { if (changed && !remote.busy) save(text.trim()) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = if (number) it.filter(Char::isDigit).take(5) else it },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = detail?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { done() }),
        trailingIcon = if (changed) ({ TextButton(::done, enabled = !remote.busy) { Text("Save") } }) else null,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Saves a number under the [name] that the admin API has for it. */
@Composable
internal fun NumberField(remote: Remote, label: String, name: String, value: Int, detail: String? = null) =
    SettingField(remote, label, "$value", detail, number = true) { text -> remote.change { set(name, text.toInt()) } }

private suspend fun AdminClient.set(name: String, value: Any) { change(name to value) }

/** A number that stands alone, with what it counts below. */
@Composable
internal fun NumberTile(number: String, name: String, symbol: Symbol, tint: Color, modifier: Modifier) = Column(
    modifier.inset().padding(horizontal = 12.dp, vertical = 10.dp).semantics(mergeDescendants = true) { },
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    SymbolIcon(symbol, Modifier.symbolSize(20.dp), tint = tint)
    FittingText(number, 19.sp, NumberStyle)
    FittingText(name, 13.sp)
}

internal const val NOTHING = "\u2013"
