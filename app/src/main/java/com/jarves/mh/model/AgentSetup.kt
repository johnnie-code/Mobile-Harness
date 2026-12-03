package com.jarves.mh.model

import java.net.URI

/** The same schema drives setup, card status and the run prerequisite check. */
enum class SetupFieldType { TEXT, SECRET, SELECT, NUMBER, TOGGLE, URL, PATH }
data class SetupField(val id: String, val label: String, val help: String, val type: SetupFieldType = SetupFieldType.TEXT,
    val required: Boolean = true, val options: List<String> = emptyList(), val section: String = "Connection") {
    fun error(value: String): String? {
        if (value.isBlank()) return if(required) "$label is required" else null
        if (value.any { it == '\n' || it == '\r' || it == '\u0000' }) return "Use a single line"
        return when(type) {
            SetupFieldType.URL -> if(runCatching { URI(value).let { it.scheme in listOf("http","https") && !it.host.isNullOrBlank() && it.userInfo==null && it.fragment==null } }.getOrDefault(false)) null else "Enter an http:// or https:// URL without credentials or a fragment"
            SetupFieldType.SELECT -> if(value in options) null else "Choose a supported $label"
            SetupFieldType.NUMBER -> if(value.toDoubleOrNull()?.isFinite()==true) null else "Enter a number"
            SetupFieldType.TOGGLE -> if(value in listOf("true","false")) null else "Choose on or off"
            SetupFieldType.PATH -> if(value.startsWith('/')) null else "Enter an absolute path"
            else -> null
        }
    }
}
data class AgentSetupSchema(val id: String, val title: String, val description: String, val fields: List<SetupField>) {
    fun errors(values: Map<String,String>) = fields.mapNotNull { f -> f.error(values[f.id].orEmpty())?.let { f.id to it } }.toMap()
    fun status(values: Map<String,String>): String = errors(values).let { if(it.isEmpty()) "Ready" else "Needs setup · ${it.size}: " + fields.filter {f -> f.id in it}.joinToString {f -> f.label} }
}

fun agentSetupSchema(id: String, name: String, description: String, loginLabel: String = "API key", requiresKey: Boolean = true, provider: ProviderKind? = null): AgentSetupSchema {
    val kind=AgentKind.entries.firstOrNull {it.stableId==id}
    val fields=when {
        kind==AgentKind.ANTIGRAVITY -> listOf(SetupField("account","Google sign-in","Connect your Google account using the sign-in action below.",SetupFieldType.SELECT,options=listOf("Connected")),
            SetupField("model","Model override","Optional: leave empty to use the account default. A model ID with an effort suffix owns that effort.",required=false,section="Model"),
            SetupField("effort","Default reasoning effort","Used when no model override is set.",SetupFieldType.SELECT,options=listOf("low","medium","high"),section="Model"))
        kind!=null -> listOf(
            SetupField("provider","Provider","Choose the account that supplies this agent's model.",SetupFieldType.SELECT,options=providersForAgent(if(kind==AgentKind.POCKETFORGE) AgentKind.CLAUDE_CODE else kind).map {it.name}),
            SetupField("url","API URL","Your provider's endpoint. Local servers may use HTTP.",SetupFieldType.URL,section="Advanced"),
            SetupField("secret","API key or subscription token",if(provider==ProviderKind.CUSTOM) "Optional for servers without authentication. Enter a key if your server requires one." else "Stored encrypted on this phone. Leave the saved value to keep it.",SetupFieldType.SECRET, required=provider!=ProviderKind.CUSTOM),
            SetupField("model","Model","Use a model ID available to your provider account.",section="Model"),
        ) + if(kind==AgentKind.DEEPSEEK_HARNESS) listOf(SetupField("protocol","API protocol","Must match the endpoint's API format.",SetupFieldType.SELECT,options=listOf("anthropic-messages","openai-completions","openai-responses"),section="Advanced")) else emptyList()
        requiresKey -> listOf(SetupField("secret",loginLabel,"Use your own account credential for $name. Stored encrypted for this agent only.",SetupFieldType.SECRET))
        else -> emptyList()
    }
    val configurableModel=if(id in setOf("pi","miii","opencode","kilo","clai","alphacode","mimo")) listOf(SetupField("model","Model","Choose an enabled model from the agent catalog.",required=id!="mimo",section="Model")) else emptyList()
    return AgentSetupSchema(id,name,description,(fields+configurableModel).sortedBy { if(it.section=="Advanced") 1 else 0 }.filterNot {(provider==ProviderKind.CLAUDE || provider?.fixedBaseUrl==true) && it.id=="url" || provider?.fixedProtocol==true && it.id=="protocol"})
}

/** Legacy shared credentials may be copied once, then each adapter owns its credential. */
fun resolveAgentSecret(own: String?, legacy: String?, migrated: Boolean): String? = own ?: legacy.takeUnless {migrated}

/** Explains the shipped adapter contract; does not advertise upstream modes it cannot launch. */
fun agentSetupInstructions(id: String): String = when(id) {
    "antigravity" -> "Use your Google account, not a Gemini API key. Install the official CLI, sign in in your browser, then paste Google's one-time code here. Browse the models available to your account after sign-in."
    "claude-code" -> "Choose a Claude subscription token or an API provider. API credentials, endpoint and model must belong to the same provider. Custom servers can work without a key."
    "deepseek-harness" -> "Choose an API provider and a model. For custom endpoints, expand Advanced and match the protocol to your server. Claude subscription tokens do not work with this harness."
    "pocketforge" -> "Phone chat uses Claude Code. Configure its provider here; the separate PocketForge server and worker connection stays in Settings."
    "copilot" -> "This adapter uses GH_TOKEN with GitHub Copilot access. Use a fine-grained personal access token with Copilot Requests permission and an eligible Copilot account. Model selection is managed by the CLI."
    "kiro" -> "This headless adapter uses KIRO_API_KEY. Generate it in the Kiro console with an eligible paid subscription. Interactive Kiro browser login is not connected by this adapter. The CLI chooses its model."
    "free-code" -> "Free.ai supplies the model without an API key. Install the CLI and keep this phone online. Availability and rate limits depend on Free.ai. No model switch is exposed by this adapter."
    "mimo" -> "Connect your Anthropic API account, prepare MiMo Code, then browse its connected provider catalog. Models are selected using MiMo's provider/model identifiers."
    "crush" -> "This adapter passes your Anthropic API key to Crush. Crush uses its configured default model; this launcher does not expose a model switch. Test a real reply after installation."
    "pi" -> "Pi runs with the Anthropic provider. Add your Anthropic API key and choose an enabled model; both are passed directly to Pi."
    "opencode" -> "OpenCode runs locally with the Anthropic provider. Your choice is passed as anthropic/model to the CLI. This adapter does not use an OpenCode subscription."
    "kilo" -> "Kilo runs locally with the Anthropic provider. Supply your Anthropic API key and browse an enabled model; the launcher passes anthropic/model."
    "alphacode" -> "AlphaCode uses its anthropic-api provider. Supply an Anthropic API key and an enabled model. Runtime installation is independent of account setup."
    "clai" -> "Clai uses its Anthropic provider in agent mode. Choose an enabled Anthropic model with your own API key, then test the installed CLI."
    "miii" -> "Miii runs with its Anthropic provider. Supply an Anthropic API key, browse an enabled model and test a real reply before starting work."
    else -> "Prepare this agent's runtime and connect the account used by its adapter."
}
