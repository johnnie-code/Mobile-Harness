package com.jarves.mh.ui

import android.app.Application
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.connections.*
import com.jarves.mh.pocketforge.*
import org.json.JSONObject

@Composable fun GitConnectionContent(c: Connection,http: IntegrationClient,busy: Boolean,run: (suspend () -> String) -> Unit) {
    val context=LocalContext.current
    val model=remember {PhoneProjectHost.get(context.applicationContext as Application)}
    var repo by remember(c.id) {mutableStateOf(c.model)}
    var title by remember(c.id) {mutableStateOf("")}
    var source by remember(c.id) {mutableStateOf("")}
    var target by remember(c.id) {mutableStateOf("dev")}
    var commit by remember(c.id) {mutableStateOf("")}
    OutlinedTextField(repo,{repo=it},label={Text("Repository: owner/name (GitLab path or numeric ID)")})
    TextButton(enabled=!busy && c.enabled,onClick={run {http.request(c,GitIntegration.listPath(c.kind)).toString()}}) {Text("List repositories (first page)")}
    TextButton(enabled=!busy && c.enabled && repo.isNotBlank(),onClick={run {http.request(c,GitIntegration.branches(c,repo)).toString()}}) {Text("List branches")}
    TextButton(enabled=!busy && c.enabled && repo.isNotBlank(),onClick={run {http.request(c,GitIntegration.reviews(c,repo)).toString()}}) {Text("View pull / merge requests")}
    OutlinedTextField(title,{title=it},label={Text("New pull request title")})
    OutlinedTextField(source,{source=it},label={Text("Source branch")})
    OutlinedTextField(target,{target=it},label={Text("Target branch")})
    TextButton(enabled=!busy && c.enabled && title.isNotBlank() && source.isNotBlank() && repo.isNotBlank(),onClick={run {GitIntegration.create(c,repo,title,source,target,http).toString()}}) {Text("Create pull / merge request")}
    Text("Native project Git uses the existing runtime and its Git authentication. The API token above is not inserted in shell commands. Stage files and configure remote authentication in the project terminal first.")
    OutlinedTextField(commit,{commit=it},label={Text("Commit message (staged changes)")})
    TextButton(enabled=!busy && c.enabled && commit.isNotBlank(),onClick={run {
        val project=model.state.value.activeProject ?: error("Open a project first")
        val quoted="'"+commit.replace("'","'\\''")+"'"
        model.executePhoneProject(JSONObject().put("operation","git").put("projectId",project.id).put("command","git commit -m $quoted")).toString()
    }}) {Text("Commit staged project changes")}
    TextButton(enabled=!busy && c.enabled,onClick={run {
        val project=model.state.value.activeProject ?: error("Open a project first")
        model.executePhoneProject(JSONObject().put("operation","git").put("projectId",project.id).put("command","git push")).toString()
    }}) {Text("Push current project branch")}
}
