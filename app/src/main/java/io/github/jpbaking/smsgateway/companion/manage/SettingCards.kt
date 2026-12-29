package io.github.jpbaking.smsgateway.companion.manage

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.github.jpbaking.smsgateway.companion.api.AdminSettings
import io.github.jpbaking.smsgateway.companion.api.AdminStatus
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Segments
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolButton
import io.github.jpbaking.smsgateway.design.SymbolRow
import io.github.jpbaking.smsgateway.design.Wrong
import io.github.jpbaking.smsgateway.design.many

private val OFTEN = listOf("daily" to "Daily", "weekly" to "Weekly", "monthly" to "Monthly")

/** The settings of the gateway. */
@Composable
internal fun SettingCards(remote: Remote, status: AdminStatus) {
    val settings = remote.settings
    if (settings == null) {
        if (remote.problem == null) Waiting("One moment\u2026")
        return
    }
    GeneralCard(remote, status, settings)
    BackupCard(remote, status, settings)
    UpdatesCard(remote, status, settings)
}

@Composable
private fun GeneralCard(remote: Remote, status: AdminStatus, settings: AdminSettings) = Section("General", Symbol.SETTINGS) {
    SettingSwitch(remote, Symbol.POWER, "Start on boot", "startOnBoot", settings.startOnBoot, "Brings the server and the admin page back after a restart of the phone or an app update.")
    HorizontalDivider()
    SettingField(remote, "Keep messages for so many days", "${settings.retentionDays}", "0 keeps them forever.", number = true) { text ->
        val days = text.toInt()
        val save = { remote.change { change("retentionDays" to days) } }
        if (days == 0 || (settings.retentionDays != 0 && days >= settings.retentionDays)) {
            save()
        } else {
            remote.ask("Keep messages on ${remote.name} for ${many(days.toLong(), "day")}?", "At the next daily cleanup, older ones are deleted for good.", "Save", danger = true, save)
        }
    }
    HorizontalDivider()
    SymbolRow(Symbol.KEY, "Signed in as \"${status.connection.key}\"", "The name of your admin key")
    Muted("The rest of the settings, such as HTTPS, the default SMS app and the admin page itself, is only on the phone.")
}

@Composable
private fun BackupCard(remote: Remote, status: AdminStatus, settings: AdminSettings) = Section("Backup", Symbol.SAVE) {
    val backup = status.backup
    if (!backup.folder) {
        Text("Nobody has chosen a folder for backups yet. On the phone, open Settings \u2192 Backup & restore.")
        return@Section
    }
    Muted("Goes into the folder \"${backup.folderName ?: "chosen on the phone"}\" on the phone, unencrypted and with all secrets. To restore one, use the phone.")
    if (backup.running) {
        Waiting("Making a backup\u2026")
    } else {
        val last = backup.lastAt
        Text(if (last == null) "None yet." else "Last one ${remote.ago(last)}" + backup.lastFile?.let { ": $it" }.orEmpty())
        backup.problem?.let { Wrong(it) }
    }
    OutlinedButton(enabled = !backup.running && !remote.busy, onClick = { remote.change { backUp() } }) { Text("Back up now") }
    HorizontalDivider()
    SettingSwitch(remote, Symbol.TIME, "Back up by itself", "backup", settings.backup)
    if (settings.backup) Often(remote, "backupFrequency", settings.backupFrequency)
    NumberField(remote, "Keep so many backups", "backupKeep", settings.backupKeep, "Older ones are deleted.")
}

@Composable
private fun UpdatesCard(remote: Remote, status: AdminStatus, settings: AdminSettings) = Section("LazyDroidSMS ${status.version}", Symbol.UPDATE) {
    val update = status.update
    val checked = update.checkedAt
    update.problem?.let { Wrong(it) }
    when {
        update.activity == "checking" -> Waiting("Looking for a new version\u2026")
        update.activity != "idle" -> Waiting("Updating\u2026 The phone is away for a few seconds.")
        update.available != null -> Text("${update.available} is available. You find it on Status.")
        checked != null -> Muted("This is the newest version. Last checked ${remote.ago(checked)}.")
    }
    SymbolButton("Check now", Symbol.REFRESH, enabled = update.activity == "idle" && !remote.busy) { remote.change { checkForUpdate() } }
    HorizontalDivider()
    SettingSwitch(remote, Symbol.UPDATE, "Update by itself", "autoUpdate", settings.autoUpdate, "Looks for new versions and installs them, except for major ones. Makes a backup first.")
    if (settings.autoUpdate) {
        Often(remote, "updateFrequency", settings.updateFrequency)
        SettingSwitch(remote, Symbol.NETWORK, "Only on Wi-Fi", "updateWifiOnly", settings.updateWifiOnly)
    }
    if (!update.alone) Muted("On this phone, somebody has to confirm each update.")
}

@Composable
private fun Often(remote: Remote, name: String, now: String) = Segments(OFTEN, now, inset = true) { to -> remote.change { change(name to to) } }
