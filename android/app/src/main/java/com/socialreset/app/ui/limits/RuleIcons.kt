package com.socialreset.app.ui.limits

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.travels

/**
 * What a rule closes. The same icons fly from its card into the editor and back. The key is the rule and not the app,
 * because one app may be in several rules on the same screen.
 */
@Composable
internal fun RuleIcons(ruleId: String, apps: List<AppRef>, modifier: Modifier = Modifier) {
    val carried = modifier.travels("rule/$ruleId")
    if (apps.size == 1) AppIcon(apps[0].packageName, apps[0].label, carried, 48.dp) else AppIconStack(apps, carried)
}
