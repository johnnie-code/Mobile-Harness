package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.jarves.mh.runtime.RepositoryBranchState
import com.jarves.mh.network.GitHubPromptReference

data class RepositoryUiState(
    val projectId: String = "",
    val requestId: Long = 0,
    val repository: String = "",
    val branches: RepositoryBranchState? = null,
    val busy: Boolean = false,
    val mutating: Boolean = false,
    val operation: String = "",
    val error: String = "",
    val references: List<GitHubPromptReference> = emptyList(),
    val referencesLoaded: Boolean = false,
)

/** Fits the existing GitHub sheet; branches are changes to this project's real checkout. */
@Composable internal fun RepositoryContext(
    state: RepositoryUiState, blocked: Boolean,
    refresh: (Boolean) -> Unit, switch: (String,Boolean) -> Unit,
    references: () -> Unit, prompt: (GitHubPromptReference) -> Unit,
) {
    var picker by remember {mutableStateOf(false)}
    var creating by remember {mutableStateOf(false)}
    var name by remember {mutableStateOf("")}
    SettingsSection("This project", "Branch changes apply to the current workspace. No automatic commit or push.") {
        if(state.busy) OperationProgress(state.operation)
        if(state.error.isNotBlank()) {
            Text(state.error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
            TextButton(onClick={if(state.operation.startsWith("Loading issues")) references() else refresh(false)},enabled=!state.busy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Try again")}
        }
        state.branches?.let { branches ->
            Text("Current branch · ${branches.current}",style=MaterialTheme.typography.titleMedium)
            if(branches.dirty) Text("Uncommitted changes · review or commit before switching branches.",style=MaterialTheme.typography.bodySmall)
            Box {
                OutlinedButton(onClick={picker=true},enabled=!state.busy && !blocked && !branches.dirty,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Switch branch")}
                DropdownMenu(picker,onDismissRequest={picker=false}) {
                    branches.branches.forEach { branch -> DropdownMenuItem(text={Text(branch)},onClick={picker=false;switch(branch,false)},modifier=Modifier.heightIn(min=KageSize.control)) }
                }
            }
            TextButton(onClick={creating=!creating},enabled=!state.busy && !blocked && !branches.dirty,modifier=Modifier.heightIn(min=KageSize.control)) {Text("New branch from here")}
            if(creating) {
                OutlinedTextField(name,{name=it},label={Text("New branch name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Button(onClick={switch(name.trim(),true);creating=false},enabled=name.isNotBlank() && !state.busy && !blocked,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Create and switch")}
            }
            TextButton(onClick={refresh(true)},enabled=!state.busy && !blocked,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Refresh remote branches")}
        }
        if(blocked) Text("Finish active work and review or save your changes before switching branches.",style=MaterialTheme.typography.bodySmall)
        TextButton(onClick=references,enabled=!state.busy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Issues and pull requests")}
        if(state.referencesLoaded) {
            Text("Shows up to 100 recently updated open items. Tap an item to ask the selected agent to investigate it. Prompts include an excerpt and a link to the full discussion. Repository text does not grant permissions.",style=MaterialTheme.typography.bodySmall)
            if(state.references.isEmpty()) KageEmptyState("No open issues or pull requests", "Refresh when something new is opened on GitHub.")
            state.references.forEach { reference ->
                KageListItem("${if(reference.pullRequest) "PR" else "Issue"} #${reference.number} · ${reference.title}",
                    "Send as a prompt",maxTitleLines=Int.MAX_VALUE,onClick={prompt(reference)})
            }
        }
    }
}
