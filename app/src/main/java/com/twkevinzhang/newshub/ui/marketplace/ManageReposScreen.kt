package com.twkevinzhang.newshub.ui.marketplace

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twkevinzhang.marketplace.RepositoryDomainState
import com.twkevinzhang.marketplace.RepositoryAccessKind
import com.twkevinzhang.marketplace.RepositoryCredentialBinding
import com.twkevinzhang.marketplace.RepositoryDomain

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageReposScreen(
    onNavigateUp: () -> Unit,
    viewModel: ManageReposViewModel = hiltViewModel(),
) {
    val domains by viewModel.repositoryDomains.collectAsStateWithLifecycle()
    val githubAccount by viewModel.githubAccount.collectAsStateWithLifecycle()
    var accountSheetOpen by remember { mutableStateOf(false) }
    var confirmGitHubLogout by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val githubLogin by viewModel.githubLogin.collectAsStateWithLifecycle()
    if (githubLogin.busy) GitHubLoginDialog(githubLogin, onCancel = viewModel::cancelGitHubLogin)
    val addRepoUrl by viewModel.addRepoUrl.collectAsStateWithLifecycle()
    val accessKind by viewModel.accessKind.collectAsStateWithLifecycle()
    val accountMode by viewModel.githubAccountMode.collectAsStateWithLifecycle()
    val revision by viewModel.repositoryRevision.collectAsStateWithLifecycle()
    val directory by viewModel.repositoryDirectory.collectAsStateWithLifecycle()
    val githubToken by viewModel.githubToken.collectAsStateWithLifecycle()
    val validationState by viewModel.validationState.collectAsStateWithLifecycle()
    val accessRequiredDomainIds by viewModel.accessRequiredDomainIds.collectAsStateWithLifecycle()
    val reauthorizationState by viewModel.reauthorizationState.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(true) }
    val busy = validationState is AddRepoValidationState.Adding
    val back: () -> Unit = {
        if (adding && !busy) {
            if (accountMode && !choosing) { viewModel.cancelAdd(); choosing = true }
            else { viewModel.cancelAdd(); adding = false }
        } else if (!adding) onNavigateUp()
    }
    BackHandler(enabled = adding) { back() }
    var removeCandidate by remember { mutableStateOf<RepositoryDomain?>(null) }

    when (val reauth = reauthorizationState) {
        RepositoryReauthorizationState.Idle -> Unit
        is RepositoryReauthorizationState.Editing -> ReauthorizationDialog(
            token = reauth.token,
            errorMessage = reauth.errorMessage,
            isVerifying = false,
            onTokenChanged = viewModel::onReplacementTokenChanged,
            onConfirm = viewModel::confirmReauthorization,
            onDismiss = viewModel::cancelReauthorization,
        )
        is RepositoryReauthorizationState.Verifying -> ReauthorizationDialog(
            token = "",
            errorMessage = null,
            isVerifying = true,
            onTokenChanged = {},
            onConfirm = {},
            onDismiss = {},
        )
    }

    removeCandidate?.let { domain ->
        AlertDialog(
            onDismissRequest = { removeCandidate = null },
            title = { Text("移除這個來源？") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeRepository(domain.id)
                    removeCandidate = null
                }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { removeCandidate = null }) { Text("取消") } },
        )
    }

    githubAccount?.takeIf { accountSheetOpen && !adding }?.let { account ->
        GitHubAccountSheet(
            login = account.login,
            onManageAuthorization = {
                accountSheetOpen = false
                uriHandler.openUri("https://github.com/settings/applications")
            },
            onLogout = { accountSheetOpen = false; confirmGitHubLogout = true },
            onDismiss = { accountSheetOpen = false },
        )
    }
    if (confirmGitHubLogout) {
        AlertDialog(
            onDismissRequest = { confirmGitHubLogout = false },
            title = { Text("登出 GitHub") },
            text = { Text("綁定此帳號的私人來源需要重新登入後才能更新。") },
            confirmButton = {
                TextButton(onClick = { confirmGitHubLogout = false; viewModel.logoutGitHub() }) { Text("登出") }
            },
            dismissButton = { TextButton(onClick = { confirmGitHubLogout = false }) { Text("取消") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (!adding) "管理來源" else if (!accountMode) "新增來源" else if (choosing) "選擇 GitHub 來源" else "加入來源") },
                navigationIcon = {
                    IconButton(onClick = back, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (!adding && githubAccount != null) {
                        IconButton(onClick = { accountSheetOpen = true }) {
                            Icon(Icons.Default.AccountCircle, contentDescription = "GitHub 帳號")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally) {
        if (adding && accountMode) {
            Box(if (choosing) Modifier.widthIn(max = 640.dp).weight(1f).padding(horizontal = 24.dp, vertical = 12.dp) else Modifier.height(0.dp)) {
                GitHubRepositoryPicker(
                    onSelect = { repo, credential -> viewModel.selectGitHubRepository(repo, credential); choosing = false },
                    onSessionChanged = { viewModel.invalidateGitHubSelection(); choosing = true },
                    selectionEnabled = !busy,
                    showRepositories = choosing,
                )
            }
        }
        if (!(adding && accountMode && choosing)) LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            if (!adding) item {
                Button(onClick = { adding = true; choosing = true; viewModel.onAccessKindChanged(RepositoryAccessKind.PUBLIC_HTTPS) },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("新增來源") }
            }
            if (adding) item {
                AddRepoSection(
                    url = addRepoUrl,
                    accessKind = accessKind,
                    accountMode = accountMode,
                    revision = revision,
                    directory = directory,
                    onAccountMode = { choosing = true; viewModel.useGitHubAccount() },
                    onRevisionChanged = viewModel::onRepositoryRevisionChanged,
                    onDirectoryChanged = viewModel::onRepositoryDirectoryChanged,
                    githubToken = githubToken,
                    state = validationState,
                    onUrlChanged = viewModel::onAddRepoUrlChanged,
                    onAccessKindChanged = viewModel::onAccessKindChanged,
                    onGithubTokenChanged = viewModel::onGithubTokenChanged,
                    onAdd = viewModel::addRepository,
                )
                if (validationState is AddRepoValidationState.Success) {
                    Button(onClick = { viewModel.cancelAdd(); adding = false },
                        modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("完成") }
                }
            }
            if (!adding) item {
                HorizontalDivider()
                Text(
                    "已加入的來源",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            if (!adding) items(domains, key = RepositoryDomain::id) { domain ->
                RepositoryDomainItem(
                    domain = domain,
                    onSuspend = { viewModel.suspendRepository(domain.id) },
                    onResume = { viewModel.resumeRepository(domain.id) },
                    onRemove = { removeCandidate = domain },
                    accessRequired = domain.id in accessRequiredDomainIds,
                    onReauthorize = { viewModel.beginReauthorization(domain.id) },
                    needsGitHubLogin = githubAccount == null &&
                        domain.access.credentialBinding == RepositoryCredentialBinding.GITHUB_ACCOUNT,
                    onGitHubLogin = viewModel::loginGitHub,
                )
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
            }
        }
    }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun AddRepoSection(
    url: String,
    accessKind: RepositoryAccessKind,
    accountMode: Boolean,
    revision: String,
    directory: String,
    onAccountMode: () -> Unit,
    onRevisionChanged: (String) -> Unit,
    onDirectoryChanged: (String) -> Unit,
    githubToken: String,
    state: AddRepoValidationState,
    onUrlChanged: (String) -> Unit,
    onAccessKindChanged: (RepositoryAccessKind) -> Unit,
    onGithubTokenChanged: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val busy = state is AddRepoValidationState.Adding
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!accountMode) Text("選擇加入方式", style = MaterialTheme.typography.titleLarge)
        if (!accountMode) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = accessKind == RepositoryAccessKind.PUBLIC_HTTPS,
                onClick = { onAccessKindChanged(RepositoryAccessKind.PUBLIC_HTTPS) },
                label = { Text("公開 HTTPS") },
                enabled = !busy,
            )
            FilterChip(
                selected = accessKind == RepositoryAccessKind.GITHUB_CONTENTS && !accountMode,
                onClick = { onAccessKindChanged(RepositoryAccessKind.GITHUB_CONTENTS) },
                label = { Text("GitHub private") },
                enabled = !busy,
            )
            FilterChip(selected = accountMode, onClick = onAccountMode, label = { Text("GitHub 帳號") }, enabled = !busy)
        }
        if (accountMode) {
            Text(url.removePrefix("https://github.com/"), style = MaterialTheme.typography.titleLarge)
        }
        if (!accountMode) OutlinedTextField(
            value = url,
            onValueChange = onUrlChanged,
            label = { Text(if (accessKind == RepositoryAccessKind.GITHUB_CONTENTS) "GitHub repository URL" else "固定 HTTPS 網址") },
            placeholder = {
                Text(
                    if (accessKind == RepositoryAccessKind.GITHUB_CONTENTS) {
                        "https://github.com/owner/private-repo"
                    } else {
                        "https://example.org/extensions"
                    },
                )
            },
            enabled = !busy && !accountMode,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (accessKind == RepositoryAccessKind.GITHUB_CONTENTS && !accountMode) {
            OutlinedTextField(
                value = githubToken,
                onValueChange = onGithubTokenChanged,
                label = { Text("Fine-grained personal access token") },
                supportingText = { Text("建議僅授予此 repository 的 Contents: read 權限。") },
                visualTransformation = PasswordVisualTransformation(),
                enabled = !busy,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        var advanced by remember(url) { mutableStateOf(false) }
        if (accessKind == RepositoryAccessKind.GITHUB_CONTENTS && url.isNotBlank()) {
            TextButton(onClick = { advanced = !advanced }, enabled = !busy) { Text(if (advanced) "收起進階設定" else "進階設定：分支與子目錄") }
        }
        if (accessKind == RepositoryAccessKind.GITHUB_CONTENTS && url.isNotBlank() && advanced) {
            OutlinedTextField(value = revision, onValueChange = onRevisionChanged, label = { Text("分支或 revision") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = directory, onValueChange = onDirectoryChanged, label = { Text("子目錄（空白表示根目錄）") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        }
        when (state) {
            AddRepoValidationState.Idle -> Button(
                onClick = onAdd,
                enabled = url.isNotBlank() && (
                    accessKind == RepositoryAccessKind.PUBLIC_HTTPS || accountMode || githubToken.isNotBlank()
                ),
                modifier = Modifier.align(Alignment.End),
            ) { Text("加入來源") }
            AddRepoValidationState.Adding -> BusyMessage("正在加入來源…")
            is AddRepoValidationState.Error -> Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(state.message, color = MaterialTheme.colorScheme.error)
            }
            is AddRepoValidationState.AccessRequired -> Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(state.message, color = MaterialTheme.colorScheme.error)
            }
            is AddRepoValidationState.Success -> Text(
                "已加入 ${state.domain.canonicalBaseUrl}",
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (state is AddRepoValidationState.Error || state is AddRepoValidationState.AccessRequired) {
            TextButton(onClick = onAdd, enabled = url.isNotBlank() && (accountMode ||
                accessKind == RepositoryAccessKind.PUBLIC_HTTPS || githubToken.isNotBlank())) { Text("重試") }
        }
    }
}

@Composable
private fun BusyMessage(text: String) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
    Text(text)
}

@Composable
private fun RepositoryDomainItem(
    domain: RepositoryDomain,
    onSuspend: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    accessRequired: Boolean,
    onReauthorize: () -> Unit,
    needsGitHubLogin: Boolean,
    onGitHubLogin: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            domain.canonicalBaseUrl,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            listOfNotNull("內建".takeIf { domain.isBuiltin }, domain.accessLabel(), domain.stateLabel()).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (accessRequired) {
            Text(
                if (domain.access.credentialBinding == RepositoryCredentialBinding.GITHUB_ACCOUNT)
                    "GitHub 更新已暫停或待確認，請使用「登入 GitHub」確認帳號及讀取權限。"
                else "需要重新授權才能讀取來源或下載 APK。",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!domain.isBuiltin) {
            Spacer(Modifier.height(2.dp))
            Row(modifier = Modifier.align(Alignment.End)) {
                if (domain.access.credentialBinding == RepositoryCredentialBinding.MANUAL_PAT) {
                    TextButton(onClick = onReauthorize) {
                        Text(if (accessRequired) "重新授權" else "更新 token")
                    }
                }
                if (needsGitHubLogin) {
                    Button(onClick = onGitHubLogin) { Text("重新登入 GitHub") }
                } else if (domain.state == RepositoryDomainState.ACTIVE) {
                    OutlinedButton(onClick = onSuspend) { Text("暫停") }
                } else {
                    OutlinedButton(onClick = onResume) { Text("恢復") }
                }
                TextButton(onClick = onRemove) { Text("移除") }
            }
        }
    }
}

@Composable
private fun ReauthorizationDialog(
    token: String,
    errorMessage: String?,
    isVerifying: Boolean,
    onTokenChanged: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        title = { Text("更新 GitHub 存取權") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = token,
                    onValueChange = onTokenChanged,
                    label = { Text("Fine-grained personal access token") },
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !isVerifying,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isVerifying) BusyMessage("正在驗證存取權…")
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isVerifying && token.isNotBlank()) {
                Text("驗證並更新")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isVerifying) { Text("取消") }
        },
    )
}

internal fun RepositoryDomain.stateLabel(): String = when (state) {
    RepositoryDomainState.ACTIVE -> "正常"
    RepositoryDomainState.SUSPENDED -> "已暫停"
}

internal fun RepositoryDomain.accessLabel(): String = when (access.kind) {
    RepositoryAccessKind.PUBLIC_HTTPS -> "公開 HTTPS"
    RepositoryAccessKind.GITHUB_CONTENTS -> if (access.credentialBinding == RepositoryCredentialBinding.GITHUB_ACCOUNT)
        "GitHub 帳號 (${access.revision}${access.repositoryPath.takeIf { it.isNotEmpty() }?.let { ":$it" }.orEmpty()})"
        else "GitHub private (${access.revision})"
}
