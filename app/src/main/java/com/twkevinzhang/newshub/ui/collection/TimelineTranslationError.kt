package com.twkevinzhang.newshub.ui.collection

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.twkevinzhang.newshub.ai.AiError

/** The list's translation failed: an icon whose menu tells why and offers a retry. */
@Composable
internal fun TimelineTranslationError(
    error: AiError,
    onRetry: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(
                    imageVector = Icons.Outlined.Translate,
                    contentDescription = "翻譯失敗",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(error.reason()) }, onClick = {}, enabled = false)
                DropdownMenuItem(
                    text = { Text("重試") },
                    onClick = {
                        expanded = false
                        onRetry()
                    },
                )
                if (error == AiError.Auth) {
                    DropdownMenuItem(
                        text = { Text("AI 設定") },
                        onClick = {
                            expanded = false
                            onOpenAiSettings()
                        },
                    )
                }
            }
        }
    }
}

private fun AiError.reason() = when (this) {
    AiError.Auth -> "驗證失敗"
    AiError.Network -> "連不上"
    AiError.RateLimited -> "請求過多"
    is AiError.Http -> "伺服器錯誤 $code"
    AiError.BadResponse -> "回應錯誤"
    AiError.Storage -> "儲存失敗"
}
