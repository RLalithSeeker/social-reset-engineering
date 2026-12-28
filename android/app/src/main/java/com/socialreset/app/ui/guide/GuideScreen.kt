package com.socialreset.app.ui.guide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType

private val PARTS = listOfNotNull(
    R.string.b_guide_limit to R.string.b_guide_limit_text,
    R.string.b_guide_schedule to R.string.b_guide_schedule_text,
    R.string.b_guide_closed to R.string.b_guide_closed_text,
    R.string.b_guide_focus to R.string.b_guide_focus_text,
    (R.string.b_guide_people to R.string.b_guide_people_text).takeIf { BuildConfig.FRIENDS },
    R.string.b_guide_emergency to R.string.b_guide_emergency_text,
)

/** Every word the app uses for something of its own, explained once. */
@Composable
fun GuideScreen(onBack: () -> Unit) = PageScreen(title = stringResource(R.string.b_guide), onBack = onBack, field = Field.Day) {
    Column(Modifier.padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        PARTS.forEach { (title, text) ->
            PlainCard {
                Text(stringResource(title), Modifier.semantics { heading() }, style = SrType.title)
                Body(stringResource(text), Modifier.padding(top = 4.dp))
            }
        }
    }
}
