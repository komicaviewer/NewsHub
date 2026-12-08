package com.twkevinzhang.newshub.ui.marketplace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.twkevinzhang.newshub.github.GitHubSessionState

@Composable
internal fun GitHubLoginDialog(state: GitHubSessionState, onCancel: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("登入 GitHub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val code = state.userCode
                if (code == null) CircularProgressIndicator() else {
                    var copied by remember(code) { mutableStateOf(false) }
                    Text("請在 GitHub 輸入授權碼：")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectionContainer { Text(code, style = MaterialTheme.typography.titleMedium) }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(code)); copied = true }) {
                            Text(if (copied) "已複製" else "複製授權碼")
                        }
                    }
                    Button(onClick = { state.verificationUri?.let(uriHandler::openUri) }) { Text("開啟 GitHub 授權頁") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("取消登入") } },
    )
}
