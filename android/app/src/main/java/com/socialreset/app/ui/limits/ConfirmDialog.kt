package com.socialreset.app.ui.limits

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType

/** Asks once before something that cannot be undone. */
@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, keep: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = SrType.headlineSmall) },
        text = { Text(text, style = SrType.body) },
        confirmButton = { QuietButton(confirm, onConfirm) },
        dismissButton = { QuietButton(keep, onDismiss) },
        containerColor = Dye.raised,
        titleContentColor = Dye.ink,
        textContentColor = Dye.ink,
    )
}
