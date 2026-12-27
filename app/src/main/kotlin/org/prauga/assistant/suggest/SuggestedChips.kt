// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.suggest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.core.IntentChoice

/** [suggested] actions to run, or Veya's examples to ask while there are none. */
@Composable
fun SuggestedChips(
    suggested: List<IntentChoice>,
    onRun: (IntentChoice) -> Unit,
    onExample: (String) -> Unit,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(PvotSpacing.S),
) {
    FlowRow(
        modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
    ) {
        if (suggested.isEmpty()) {
            SuggestedForNow.EXAMPLES.forEach { example ->
                val text = stringResource(example)
                SuggestionChip(onClick = { onExample(text) }, label = { Text(text) })
            }
        } else {
            suggested.forEach { choice ->
                SuggestionChip(onClick = { onRun(choice) }, label = { Text(choice.displayName) })
            }
        }
    }
}
