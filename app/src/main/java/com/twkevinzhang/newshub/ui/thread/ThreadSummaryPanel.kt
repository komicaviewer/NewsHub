package com.twkevinzhang.newshub.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.ui.component.reason
import com.twkevinzhang.newshub.ui.theme.Futaba

/** The thread summary at the head of the list: the offer, the card, or why it failed. */
@Composable
internal fun ThreadSummaryPanel(
    state: SummaryUi,
    onSummarize: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp)
    when (state) {
        SummaryUi.Hidden -> Unit
        SummaryUi.Offer -> OutlinedButton(onClick = onSummarize, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Icon(Icons.Outlined.Summarize, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("總結", modifier = Modifier.padding(start = 8.dp))
        }
        SummaryUi.Loading -> SummaryFrame(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryHeading("總結", Modifier.weight(1f))
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        is SummaryUi.Ready -> SummaryFrame(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SummaryHeading("總結 · 依 ${state.coveredCount} 則", Modifier.weight(1f))
                if (state.stale) {
                    IconButton(onClick = onSummarize, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "重新總結", modifier = Modifier.size(18.dp))
                    }
                }
            }
            // Model output: plain text only, no links or markup.
            Text(text = state.content, style = MaterialTheme.typography.bodyMedium)
        }
        is SummaryUi.Failed -> SummaryFrame(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.error.reason(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                if (state.error == AiError.Auth) TextButton(onClick = onOpenAiSettings) { Text("AI 設定") }
                TextButton(onClick = onSummarize) { Text("重試") }
            }
        }
    }
}

@Composable
private fun SummaryFrame(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Futaba.Panel)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        content()
    }
}

@Composable
private fun SummaryHeading(text: String, modifier: Modifier) {
    Text(text = text, modifier = modifier, style = MaterialTheme.typography.labelLarge, color = Futaba.Ink)
}
