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
            SetupField("url","API URL","Your provider's endpoint. Local servers may use HTTP.",SetupFieldType.URL),
            SetupField("secret","API key or subscription token",if(provider==ProviderKind.CUSTOM) "Optional for servers without authentication. Enter a key if your server requires one." else "Stored encrypted on this phone. Leave the saved value to keep it.",SetupFieldType.SECRET, required=provider!=ProviderKind.CUSTOM),
            SetupField("model","Model","Use a model ID available to your provider account.",section="Model"),
        ) + if(kind==AgentKind.DEEPSEEK_HARNESS) listOf(SetupField("protocol","API protocol","Must match the endpoint's API format.",SetupFieldType.SELECT,options=listOf("anthropic-messages","openai-completions","openai-responses"))) else emptyList()
        requiresKey -> listOf(SetupField("secret",loginLabel,"Use your own account credential for $name. Stored encrypted for this agent only.",SetupFieldType.SECRET))
        else -> emptyList()
    }
    val configurableModel=if(id in setOf("pi","miii","opencode","kilo","clai","alphacode")) listOf(SetupField("model","Model","Use an Anthropic model ID enabled for your account.",section="Model")) else emptyList()
    return AgentSetupSchema(id,name,description,(fields+configurableModel).filterNot {provider==ProviderKind.CLAUDE && it.id=="url"})
}

/** Legacy shared credentials may be copied once, then each adapter owns its credential. */
fun resolveAgentSecret(own: String?, legacy: String?, migrated: Boolean): String? = own ?: legacy.takeUnless {migrated}
