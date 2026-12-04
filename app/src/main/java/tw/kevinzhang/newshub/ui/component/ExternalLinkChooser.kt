package tw.kevinzhang.newshub.ui.component

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tw.kevinzhang.extension_api.ExternalLinkHandle
import tw.kevinzhang.newshub.auth.ExternalLinkPreview
import tw.kevinzhang.newshub.auth.WebPageGrant
import tw.kevinzhang.newshub.auth.sourceSessionManager
import tw.kevinzhang.newshub.ui.thread.InAppWebViewDialog

/** A post-body link: the user picks the external browser or the in-app WebView for it. */
@Composable
internal fun ExternalLinkButton(handleModel: String, label: @Composable (String) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val sessionManager = remember(context) { context.sourceSessionManager() }
    val handle = remember(handleModel) { ExternalLinkHandle.parse(handleModel) }
    var preview by remember { mutableStateOf<ExternalLinkPreview?>(null) }
    var webPage by remember { mutableStateOf<WebPageGrant?>(null) }

    TextButton(
        onClick = {
            handle ?: return@TextButton
            preview = runCatching { sessionManager.peekExternalLink(handle) }.getOrNull()
            if (preview == null) Toast.makeText(context, "連結已失效", Toast.LENGTH_SHORT).show()
        },
        enabled = handle != null,
        contentPadding = PaddingValues(0.dp),
        shape = RectangleShape,
    ) { label(if (handle == null) "連結已封鎖" else "開啟連結") }

    val current = preview
    if (current != null && handle != null) {
        ExternalLinkChooserDialog(
            url = current.url,
            onDismiss = { preview = null },
            onOpenInBrowser = {
                preview = null
                runCatching { uriHandler.openUri(sessionManager.consumeExternalLink(handle)) }
                    .onFailure { Toast.makeText(context, "無法開啟連結", Toast.LENGTH_SHORT).show() }
            },
            onOpenInWebView = {
                preview = null
                webPage = runCatching { sessionManager.consumeExternalLinkForWebView(handle) }.getOrNull()
                if (webPage == null) {
                    Toast.makeText(context, "此連結不允許在 App 內開啟", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
    webPage?.let { grant -> InAppWebViewDialog(grant = grant, onDismiss = { webPage = null }) }
}

@Composable
internal fun ExternalLinkChooserDialog(
    url: String?,
    onDismiss: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onOpenInWebView: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = url?.let {
            {
                Text(
                    text = Uri.parse(it).host.orEmpty(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                url?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = onOpenInBrowser, modifier = Modifier.fillMaxWidth()) {
                    Text("使用外部瀏覽器開啟")
                }
                TextButton(onClick = onOpenInWebView, modifier = Modifier.fillMaxWidth()) {
                    Text("使用 WebView 開啟")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
