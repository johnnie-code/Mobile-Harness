package com.jarves.mh.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.originalAgentKinds

/** Embeds upstream's agent surface in the fork's existing navigation shell. */
@Composable
internal fun OriginalAgentHub(state: AppUiState, model: MainViewModel, onClose: (() -> Unit)? = null) {
    var mcpServers by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = onClose != null && !mcpServers) { onClose?.invoke() }
    val kind = state.agentKind.takeIf { it in originalAgentKinds } ?: AgentKind.CLAUDE_CODE
    if (mcpServers) {
        McpServersScreen { mcpServers = false }
        return
    }
    Column(Modifier.fillMaxSize()) {
        if (onClose != null) TextButton(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(com.jarves.mh.R.string.action_back)) }
        AgentScreen(
            state = state.copy(agentKind = kind, primaryAgentKind = state.primaryAgentKind.takeIf { it in originalAgentKinds } ?: AgentKind.CLAUDE_CODE),
            onSaveProvider = model::updateProvider,
            onDiscoverModels = model::discoverModels,
            onValidateProvider = model::validateProvider,
            onPing = model::pingApi,
            getSavedApiKey = model::getSavedApiKey,
            getSavedApiKeys = model::getSavedApiKeys,
            onAddApiKey = model::addApiKey,
            onActivateApiKey = model::activateApiKey,
            onRemoveApiKey = model::removeApiKey,
            onSelectAgent = model::selectOriginalAgent,
            onInstallAgent = model::installAgent,
            onCheckAgentUpdates = model::checkAgentUpdates,
            onUpdateAgent = model::updateAgent,
            onStartAntigravityLogin = model::startAntigravityLogin,
            onSubmitAntigravityCode = model::submitAntigravityCode,
            onLogoutAntigravity = model::logoutAntigravity,
            onRefreshAntigravityModels = { model.refreshAntigravityModels() },
            onSetAntigravityModel = model::setAntigravityModel,
            onSetAntigravityEffort = model::setAntigravityEffort,
            onOpenMcpServers = { mcpServers = true },
        )
    }
}
