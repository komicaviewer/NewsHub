package com.twkevinzhang.newshub.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(
    onNavigateUp: () -> Unit,
    bottomOverlayHeight: Dp,
    viewModel: AiSettingsViewModel = hiltViewModel(),
) {
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回設定")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(bottom = imeBottomPadding(imeBottom, bottomOverlayHeight))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Field("服務網址", viewModel.url, viewModel::onUrlChange, keyboardType = KeyboardType.Uri)
            Field("API Token", viewModel.token, viewModel::onTokenChange, secret = true)
            ModelField(viewModel.model, viewModel.models, viewModel::onModelChange)
            Field("CF-Access-Client-Id", viewModel.cfClientId, viewModel::onCfClientIdChange)
            Field(
                "CF-Access-Client-Secret",
                viewModel.cfClientSecret,
                viewModel::onCfClientSecretChange,
                secret = true,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = viewModel::save) { Text("儲存") }
                OutlinedButton(onClick = viewModel::testConnection, enabled = !viewModel.testing) {
                    Text("測試連線")
                }
            }
            if (viewModel.testing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    TextButton(onClick = viewModel::cancelTest) { Text("取消") }
                }
            }
            viewModel.status?.let { StatusRow(it) }

            TextButton(onClick = viewModel::clearCache) { Text("清除翻譯與總結") }
            TextButton(onClick = viewModel::clearConfig) { Text("清除設定") }
        }
    }
}

/** The route already ends above the bottom bar, so only the keyboard's excess over it is added. */
internal fun imeBottomPadding(ime: Dp, bottomOverlay: Dp): Dp = (ime - bottomOverlay).coerceAtLeast(0.dp)

@Composable
private fun Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    secret: Boolean = false,
    keyboardType: KeyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboardType),
        trailingIcon = trailingIcon,
    )
}

@Composable
private fun ModelField(model: String, models: List<String>, onModelChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Field(
            label = "模型",
            value = model,
            onValueChange = onModelChange,
            trailingIcon = if (models.isEmpty()) null else {
                {
                    IconButton(onClick = { expanded = true }) {
                        Icon(Icons.Outlined.ArrowDropDown, contentDescription = "選取模型")
                    }
                }
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            models.forEach { id ->
                DropdownMenuItem(
                    text = { Text(id) },
                    onClick = {
                        onModelChange(id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusRow(status: AiSettingsStatus) {
    val color = if (status.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (status.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = color,
        )
        Text(status.label, color = color)
    }
}
