package com.twkevinzhang.newshub.ui.component

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.twkevinzhang.newshub.auth.WebPageGrant
import com.twkevinzhang.newshub.ui.thread.InAppWebViewDialog

internal const val LINK_COPIED_MESSAGE = "已複製連結"

/** A post-body link: the user picks the external browser or the in-app WebView for it. */
@Composable
internal fun ExternalLinkButton(url: String, label: @Composable (String) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val httpUrl = remember(url) { url.toHttpUrlOrNull()?.toString() }
    var choosing by remember { mutableStateOf(false) }
    var webPage by remember { mutableStateOf<WebPageGrant?>(null) }

    TextButton(
        onClick = { choosing = true },
        enabled = httpUrl != null,
        contentPadding = PaddingValues(0.dp),
        shape = RectangleShape,
    ) { label(if (httpUrl == null) "連結已封鎖" else "開啟連結") }

    if (choosing && httpUrl != null) {
        ExternalLinkChooserDialog(
            url = httpUrl,
            onDismiss = { choosing = false },
            onOpenInBrowser = {
                choosing = false
                runCatching { uriHandler.openUri(httpUrl) }
                    .onFailure { Toast.makeText(context, "無法開啟連結", Toast.LENGTH_SHORT).show() }
            },
            onOpenInWebView = {
                choosing = false
                webPage = WebPageGrant(httpUrl, referer = null, cookies = emptyList())
            },
            onCopyLink = {
                choosing = false
                clipboard.setText(AnnotatedString(httpUrl))
                Toast.makeText(context, LINK_COPIED_MESSAGE, Toast.LENGTH_SHORT).show()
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
    onCopyLink: () -> Unit,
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
                Column {
                    ChooserRow(Icons.Filled.OpenInBrowser, "使用外部瀏覽器開啟", onOpenInBrowser)
                    ChooserRow(Icons.Outlined.Language, "使用 WebView 開啟", onOpenInWebView)
                    ChooserRow(Icons.Outlined.ContentCopy, "複製連結", onCopyLink)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ChooserRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}
