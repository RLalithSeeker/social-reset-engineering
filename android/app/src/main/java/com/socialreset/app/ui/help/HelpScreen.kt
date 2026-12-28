package com.socialreset.app.ui.help

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.AppContainer
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.core.logging.CrashLog
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.LocalSnack
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.limits.ConfirmDialog
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType
import java.time.LocalDate
import kotlinx.coroutines.launch

private const val POLICY_LINK = "https://github.com/RLalithSeeker/social-reset-engineering/blob/main/docs/PRIVACY.md"

@Composable
fun HelpRoute(onGuide: () -> Unit, onPrivacy: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as SocialResetApp
    val viewModel = containerViewModel { container, _ ->
        HelpViewModel(
            container.ruleRepository, container.keeperRepository, container::forgetOnRelay,
            wipe = { app.getSystemService(ActivityManager::class.java).clearApplicationUserData() },
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val files = app.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        // "wt": a longer file that is written over must not keep its old end.
        if (uri != null) viewModel.save { files.openOutputStream(uri, "wt") }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.restore { files.openInputStream(uri) }
    }
    val news = state.news?.let { newsText(it) }
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(news) {
        if (news != null) {
            scope.launch { snack.showSnackbar(news) }
            viewModel.newsSeen()
        }
    }
    var name by rememberSaveable { mutableStateOf(app.container.pairingCoordinator.displayName) }
    HelpScreen(
        busy = state.busy,
        name = name,
        onName = {
            app.container.pairingCoordinator.rename(it)
            name = app.container.pairingCoordinator.displayName
        },
        report = { problemReport(app.container) },
        onGuide = onGuide,
        onSend = { text -> ifPossible { context.send(text) } },
        onSave = { ifPossible { save.launch("social-reset-${LocalDate.now()}.json") } },
        // Some file apps do not know .json and would grey the file out.
        onRestore = { ifPossible { restore.launch(arrayOf("*/*")) } },
        onPrivacy = onPrivacy,
        onDelete = viewModel::deleteEverything,
        onBack = onBack,
    )
}

/** Not every phone has a file picker, a browser or an app to send with. */
private fun ifPossible(open: () -> Unit) {
    try {
        open()
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
private fun newsText(news: HelpNews): String = when (news) {
    HelpNews.Saved -> stringResource(R.string.b_backup_saved)
    HelpNews.SaveFailed -> stringResource(R.string.b_backup_save_failed)
    is HelpNews.Restored ->
        if (news.rules == 0) stringResource(R.string.b_backup_nothing_new) else stringResource(R.string.b_backup_restored, news.rules)
    HelpNews.NotABackup -> stringResource(R.string.b_backup_wrong_file)
    HelpNews.DeleteFailed -> stringResource(R.string.b_delete_failed)
}

private fun Context.send(text: String) {
    val message = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Social Reset ${BuildConfig.VERSION_NAME}")
        .putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(message, getString(R.string.b_report_send)))
}

/** Says how the app is set up, never which apps are limited. The user reads it before it goes anywhere. */
private fun problemReport(container: AppContainer): String {
    val status = container.permissionChecker.status()
    val rules = container.ruleRepository.snapshot()
    fun yes(value: Boolean) = if (value) "yes" else "NO"
    return listOf(
        "What happened:",
        "",
        "",
        "Social Reset ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
        "Accessibility: ${yes(status.accessibilityEnabled)}, running: ${yes(status.enforcementRunning)}",
        "Usage access: ${yes(status.usageAccess)}",
        "Notifications: ${yes(status.notificationsAllowed)}",
        "Runs in the background: ${yes(status.batteryUnrestricted)}",
        "Daily limits: ${rules.count { it is DailyLimit }}, schedules: ${rules.count { it !is DailyLimit }}",
        "Last error: ${CrashLog.last() ?: "none"}",
    ).joinToString("\n")
}

@Composable
fun HelpScreen(
    busy: Boolean,
    name: String,
    onName: (String) -> Unit,
    report: () -> String,
    onGuide: () -> Unit,
    onSend: (String) -> Unit,
    onSave: () -> Unit,
    onRestore: () -> Unit,
    onPrivacy: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var reading by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf<String?>(null) }
    PageScreen(title = stringResource(R.string.b_help), onBack = onBack, field = Field.Day) {
        SectionTitle(stringResource(R.string.b_help_section), first = true)
        PlainCard {
            ListRow(stringResource(R.string.b_guide), detail = stringResource(R.string.b_guide_new_text), onClick = onGuide, chevron = true)
            Hairline()
            ListRow(stringResource(R.string.b_report), detail = stringResource(R.string.b_report_text), onClick = { reading = report() }, chevron = true)
        }
        SectionTitle(stringResource(R.string.b_backup))
        PlainCard {
            ListRow(
                stringResource(R.string.b_backup_save), detail = stringResource(R.string.b_backup_save_text),
                onClick = onSave.takeIf { !busy }, chevron = true,
            )
            Hairline()
            ListRow(
                stringResource(R.string.b_backup_restore), detail = stringResource(R.string.b_backup_restore_text),
                onClick = onRestore.takeIf { !busy }, chevron = true,
            )
        }
        SectionTitle(stringResource(R.string.b_your_data))
        PlainCard {
            if (BuildConfig.FRIENDS) {
                ListRow(
                    stringResource(R.string.b_pair_name), detail = name.ifBlank { stringResource(R.string.b_pair_name_text) },
                    onClick = { newName = name }, chevron = true,
                )
                Hairline()
            }
            ListRow(stringResource(R.string.b_privacy), detail = stringResource(R.string.b_privacy_short), onClick = onPrivacy, chevron = true)
            Hairline()
            ListRow(
                stringResource(R.string.b_delete_all),
                detail = stringResource(if (busy) R.string.b_working else R.string.b_delete_all_text),
                onClick = { deleting = true }.takeIf { !busy }, chevron = true,
            )
        }
        Small(stringResource(R.string.b_version, BuildConfig.VERSION_NAME), Modifier.padding(top = 20.dp, bottom = 24.dp))
    }
    newName?.let { typed ->
        SrSheet({ newName = null }, stringResource(R.string.b_pair_name)) {
            Body(stringResource(R.string.b_your_name_text), Modifier.padding(top = 8.dp, bottom = 12.dp))
            SrTextField(value = typed, onValueChange = { newName = it }, label = stringResource(R.string.b_pair_name), maxLength = 40)
            PrimaryButton(
                stringResource(R.string.b_pair_name_save),
                {
                    onName(typed)
                    newName = null
                },
                Modifier.padding(top = 16.dp).fillMaxWidth(), enabled = typed.isNotBlank(),
            )
        }
    }
    reading?.let { text ->
        SrSheet({ reading = null }, stringResource(R.string.b_report)) {
            Body(stringResource(R.string.b_report_sheet), Modifier.padding(top = 8.dp, bottom = 12.dp))
            Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) { Small(text) }
            PrimaryButton(
                stringResource(R.string.b_report_send),
                {
                    reading = null
                    onSend(text)
                },
                Modifier.padding(top = 16.dp).fillMaxWidth(),
            )
        }
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.b_delete_title),
            text = stringResource(if (BuildConfig.FRIENDS) R.string.b_delete_text_friends else R.string.b_delete_text),
            confirm = stringResource(R.string.b_delete_yes),
            keep = stringResource(R.string.b_keep_it),
            onConfirm = { deleting = false; onDelete() },
            onDismiss = { deleting = false },
        )
    }
}

private val PRIVACY = listOfNotNull(
    R.string.b_privacy_stays to R.string.b_privacy_stays_text,
    R.string.b_privacy_access to R.string.b_privacy_access_text,
    (R.string.b_privacy_friends to R.string.b_privacy_friends_text).takeIf { BuildConfig.FRIENDS },
    R.string.b_privacy_none to R.string.b_privacy_none_text,
    R.string.b_privacy_you to R.string.b_privacy_you_text,
)

/** The policy in short, readable without a network. */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    PageScreen(title = stringResource(R.string.b_privacy), onBack = onBack, field = Field.Day) {
        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            PRIVACY.forEach { (title, text) ->
                PlainCard {
                    Text(stringResource(title), Modifier.semantics { heading() }, style = SrType.title)
                    Body(stringResource(text), Modifier.padding(top = 4.dp))
                }
            }
        }
        ListRow(
            stringResource(R.string.b_privacy_full),
            onClick = { ifPossible { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(POLICY_LINK))) } }, chevron = true,
        )
        Spacer(Modifier.height(24.dp))
    }
}
