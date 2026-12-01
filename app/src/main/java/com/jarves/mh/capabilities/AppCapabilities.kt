package com.jarves.mh.capabilities

import android.app.Application
import com.jarves.mh.connections.*
import com.jarves.mh.data.*
import com.jarves.mh.nex.NexStore
import com.jarves.mh.pocketforge.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.UUID

/** UI and both transports use this process-wide registry, never a per-agent dispatcher. */
object AppCapabilities {
    private var registry: CapabilityRegistry? = null
    @Synchronized fun get(app: Application): CapabilityRegistry = registry ?: build(app).also { registry=it }
    private fun build(app: Application): CapabilityRegistry {
        val r=CapabilityRegistry(); val nex=NexStore.at(app.filesDir)
        val records by lazy { WorkspaceRecords.at(app.filesDir) }; val ledger by lazy { DeviceLedger.at(app.filesDir) }
        val store=ConnectionStore(File(app.filesDir,"connections.json")); val vault=ApiKeyVault(app)
        val http=IntegrationClient(vault)
        fun op(name: String, description: String, vararg fields: Pair<String,String>, run: suspend (JSONObject)->Any) =
            r.register(Capability(name,description,CapabilityRegistry.schema(*fields),run))
        fun connection(p: JSONObject): Connection = store.list().firstOrNull { it.id==p.getString("connectionId") && it.enabled } ?: throw NoSuchElementException("Enabled connection not found")
        fun model()=PhoneProjectHost.get(app)
        fun project(id: String) = model().state.value.projects.firstOrNull { it.id==id } ?: throw NoSuchElementException("Code project not found")
        suspend fun native(p: JSONObject, operation: String, extra: JSONObject=JSONObject()): JSONObject {
            project(p.getString("projectId"))
            extra.put("operation",operation).put("projectId",p.getString("projectId"))
            return model().executePhoneProject(extra)
        }
        val promotionMutex=Mutex()
        NexCapabilities.install(r,nex)
        val pcSettings=PocketforgeSettings(app)
        val pc=com.jarves.mh.cloudpc.CloudPcClient({pcSettings.endpoint},{pcSettings.token()})
        op("cloudpc.status","Read Cloud PC state without exposing machine credentials") { withContext(Dispatchers.IO) { pc.status() } }
        listOf("start","stop","restart").forEach { action -> op("cloudpc.$action","Request Cloud PC $action") { withContext(Dispatchers.IO) { pc.control(action) } } }
        op("cloudpc.exec","Submit an asynchronous command on the shared Cloud PC", "cmd" to "string", "cwd?" to "string", "env?" to "object", "timeout_ms?" to "integer", "tty?" to "boolean") { p -> withContext(Dispatchers.IO) { pc.exec(p) } }
        op("cloudpc.jobs","List Cloud PC jobs") { withContext(Dispatchers.IO) { pc.jobs() } }
        op("cloudpc.job","Poll Cloud PC job logs", "id" to "string", "since?" to "string") { p -> withContext(Dispatchers.IO) { pc.job(p.getString("id"),p.optString("since")) } }

        op("nex.projects.promote","Promote idea using the existing code project registry", "id" to "string") { params -> withContext(NonCancellable) { promotionMutex.withLock {
            val idea=nex.get("projects",params.getString("id"))
            check(idea.optString("codeProjectId").isBlank()) { "Idea already promoted" }
            val output=withContext(Dispatchers.Main) { model().executePhoneProject(JSONObject().put("operation","create").put("name",idea.getString("title"))) }
            nex.save("projects",JSONObject().put("id",idea.getString("id")).put("codeProjectId",output.getJSONObject("project").getString("id")))
        } } }
        op("vault.list","List captured artifacts") { JSONArray(ledger.rows("artifacts")) }
        listOf("get","share").forEach { action -> op("vault.$action","Get artifact metadata and app-private share path; UI uses FileProvider for recipient grants", "id" to "string") {
            val file=ledger.artifact(it.getString("id")); JSONObject().put("path",file.absolutePath).put("size",file.length())
        } }
        op("checkpoints.list","List tasks and saved checkpoints") { JSONArray(ledger.rows("tasks")) }
        listOf("pause","resume","cancel").forEach { action -> op("checkpoints.$action","Request task $action", "key" to "string", "projectId" to "string") {
            val task=ledger.rows("tasks").firstOrNull { t -> t.optString("key")==it.getString("key") && t.optString("project")==it.getString("projectId") } ?: throw NoSuchElementException("Checkpoint not in project")
            check(PocketforgeWorkerService.isRunning.value && PocketforgeWorkerService.currentTask.value==task.getString("key")) { "Task is not active in the phone worker" }
            if(action!="cancel") require(task.optString("operation") in setOf("terminal","git","build")) { "Only native process jobs support pause/resume" }
            project(it.getString("projectId")); ledger.control(task.getString("key"), when(action) { "resume" -> "run"; else -> action }); JSONObject().put("requested",action)
        } }
        op("checkpoints.restore","Restore saved before-images; overwrites later edits to saved paths", "key" to "string", "projectId" to "string") {
            val id=it.getString("projectId")
            project(id)
            require(ledger.rows("tasks").any { t -> t.optString("key")==it.getString("key") && t.optString("project")==id })
            model().phoneRollback(ledger,it.getString("key"),id); JSONObject().put("restored",true)
        }
        op("activity.query","Query durable device activity", "query?" to "string", "projectId?" to "string") { p -> JSONArray(ledger.rows("activity").filter { (p.optString("projectId").isBlank() || it.optString("project")==p.optString("projectId")) && it.toString().contains(p.optString("query"),true) }) }
        op("connections.list","List connection metadata without credentials") { JSONArray(store.list().map { it.json() }) }
        op("connections.status","Read connection status including disabled connections", "connectionId" to "string") { p -> store.list().firstOrNull { it.id==p.getString("connectionId") }?.json() ?: throw NoSuchElementException("Connection not found") }
        op("connections.test","Test saved connection with its existing adapter", "connectionId" to "string") {
            val c=connection(it)
            try { val output=http.test(c); store.save(c.copy(status=output.take(1000))); output }
            catch(e: Exception) { store.save(c.copy(status="Test failed (${e.javaClass.simpleName})")); throw e }
        }
        listOf("choose","explain").forEach { action -> op("router.$action","Rank enabled models using saved model-name heuristics", "goal?" to "string") { p ->
            val goal=p.optString("goal","balanced"); require(goal in listOf("balanced","speed","cost","complexity"))
            JSONArray(ModelRouter.rank(store.list(),RoutingPreference(goal)).map { JSONObject().put("connectionId",it.connection.id).put("model",it.connection.model).put("reason",it.reason) })
        } }
        op("jobs.list","List scheduled jobs") { JSONArray(records.rows("jobs")) }
        op("jobs.create","Schedule provider, terminal or build job", "prompt" to "string", "delayMinutes?" to "integer", "repeatMinutes?" to "integer", "projectId?" to "string", "operation?" to "string") {
            if(it.optString("projectId").isNotBlank()) project(it.getString("projectId"))
            val job=JobSpec(UUID.randomUUID().toString(),it.getString("prompt"),it.optLong("delayMinutes"),it.optLong("repeatMinutes"),it.optString("projectId"),it.optString("operation","provider")); AgentJobs.schedule(app,job); job.json()
        }
        op("jobs.cancel","Cancel a job", "id" to "string") { p -> require(records.rows("jobs").any { it.getString("id")==p.getString("id") }); AgentJobs.cancel(app,p.getString("id")); JSONObject().put("cancelled",true) }
        listOf("read","search").forEach { action -> op("memory.$action","Read/search project-scoped memory", "projectId" to "string", "query?" to "string") { project(it.getString("projectId")); JSONArray(ProjectMemory(records).search(it.getString("projectId"),it.optString("query"))) } }
        op("memory.delete","Delete project-scoped memory", "projectId" to "string", "id" to "string") { p ->
            project(p.getString("projectId")); require(ProjectMemory(records).search(p.getString("projectId")).any { it.getString("id")==p.getString("id") })
            records.remove("memory",p.getString("id")); JSONObject().put("deleted",true)
        }
        op("memory.write","Write project-scoped memory", "projectId" to "string", "category" to "string", "text" to "string") { project(it.getString("projectId")); ProjectMemory(records).write(it.getString("projectId"),it.getString("category"),it.getString("text")); JSONObject().put("saved",true) }
        op("skills.list","List saved skills") { JSONArray(records.rows("skills")) }
        op("skills.run","Run saved skill recipe and configured provider", "id" to "string", "task" to "string") { p -> Skills.execute(records.rows("skills").firstOrNull { it.getString("id")==p.getString("id") } ?: throw NoSuchElementException("Skill not found"),p.getString("task"),store,http) }
        op("search.universal","Search durable local work, chats, NEX, artifacts, memory and jobs", "query" to "string", "projectId?" to "string") { p ->
            val docs=mutableListOf<SearchDocument>(); val prefs=AppPreferences(app)
            prefs.loadProjects().forEach { project ->
                docs+=SearchDocument(project.id,"projects",project.id,project.name,project.description)
                prefs.loadProjectChats(project.id).forEach { chat -> prefs.loadMessages(project.id,chat.id).forEach { m -> docs+=SearchDocument(m.id,"chats",project.id,chat.title,m.text,chat.id) } }
            }
            listOf("tasks","activity","artifacts").forEach { key -> ledger.rows(key).forEach { docs+=SearchDocument(it.optString("id",it.optString("key")),key,it.optString("project"),key,it.toString()) } }
            listOf("memory","messages","skills","jobs","job-history","deliveries","orchestration").forEach { key -> records.rows(key).forEach { docs+=SearchDocument(it.getString("id"),key,it.optString("project"),it.optString("title",key),it.toString()) } }
            NexStore.kinds.forEach { key -> nex.list(key).forEach { docs+=SearchDocument(it.getString("id"),"nex.$key",it.optString("projectId"),it.getString("title"),it.toString()) } }
            JSONArray(SessionSearch.find(docs,p.getString("query"),project=p.optString("projectId")).map { JSONObject().put("id",it.id).put("type",it.type).put("title",it.title).put("project",it.project).put("text",it.text).put("target",it.target) })
        }
        listOf("navigate","read","click","fill","screenshot").forEach { action ->
            val fields=when(action) { "navigate" -> arrayOf("url" to "string"); "click" -> arrayOf("selector" to "string"); "fill" -> arrayOf("selector" to "string", "text" to "string"); else -> emptyArray() }
            op("browser.$action","Operate attached app browser: $action", *fields) { BrowserController.execute(it.put("operation",action)) }
        }
        op("git.repos","List connected remote repositories", "connectionId" to "string") { val c=connection(it); http.request(c,GitIntegration.listPath(c.kind)) }
        op("git.branches","List remote branches", "connectionId" to "string", "repo" to "string") { val c=connection(it); http.request(c,GitIntegration.branches(c,it.getString("repo"))) }
        op("git.commit","Commit staged project changes", "projectId" to "string", "message" to "string") { native(it,"git",JSONObject().put("command","git commit -m ${quote(it.getString("message"))}")) }
        op("git.push","Push current project branch without force", "projectId" to "string") { native(it,"git",JSONObject().put("command","git push")) }
        op("cloud.list","List cloud projects/services", "connectionId" to "string") { val c=connection(it); http.request(c,CloudIntegration.projects(c.kind)) }
        op("cloud.deploy","Trigger vendor deployment with explicit vendor payload", "connectionId" to "string", "resourceId" to "string", "payload" to "object") { val c=connection(it); http.request(c,CloudIntegration.deploy(c.kind,it.getString("resourceId")),"POST",it.getJSONObject("payload")) }
        listOf("adb","ssh").forEach { action -> op("device.$action","Run command against an already paired/trusted target", "projectId" to "string", "target" to "string", "command" to "string") {
            val target=it.getString("target"); require(target.matches(Regex("[A-Za-z0-9_.@:-]+")) && !target.startsWith("-"))
            native(it,"terminal",JSONObject().put("command",if(action=="adb") "adb -s ${quote(target)} shell ${quote(it.getString("command"))}" else "ssh -o BatchMode=yes -o StrictHostKeyChecking=yes -- ${quote(target)} ${quote(it.getString("command"))}"))
        } }
        op("channels.send","Send a message through configured channel", "connectionId" to "string", "text" to "string") { ChannelGateway.send(connection(it),vault,it.getString("text")) }
        op("worker.capabilities","List this phone's available tools") { r.tools() }
        op("worker.accept_jobs","Read or set whether worker accepts new jobs", "enabled?" to "boolean") { if(it.has("enabled")) ledger.accepting(it.getBoolean("enabled")); JSONObject().put("accepting",ledger.accepting()) }
        // Keep pf11 callers working without advertising a name rejected by pf12 transports.
        r.registerAlias("worker.acceptJobs", "worker.accept_jobs")
        return r
    }
    private fun quote(s: String)="'"+s.replace("'","'\\''")+"'"
}
