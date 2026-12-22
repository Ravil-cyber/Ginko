package io.github.hazymorning.ginko.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.widget.WidgetSizeRegistry

/** Size is selected before invoking the launcher, which owns the actual placement decision. */
@Composable
fun PinSizeDialog(
    initial: Pair<Int, Int> = 2 to 2,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sizes = WidgetSizeRegistry.supported
    var selected by rememberSaveable {
        mutableIntStateOf(sizes.indexOf(initial).takeIf { it >= 0 } ?: sizes.indexOf(2 to 2))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.template_add_to_home)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                sizes.withIndex().chunked(2).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { (index, span) ->
                            FilterChip(
                                selected = selected == index,
                                onClick = { selected = index },
                                label = { Text("${span.first} × ${span.second}") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { sizes[selected].let { onConfirm(it.first, it.second) } }) {
                Text(stringResource(R.string.template_add_to_home))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
