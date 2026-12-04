package com.jarves.mh.runtime

/** Shared lifecycle used by phone rows; transport details stay inside each bridge. */
class PhoneAgentSetupException(val recoveryMessage: String, cause: Throwable? = null) : IllegalStateException(recoveryMessage, cause)

enum class PhoneSetupStage { CHECKING, INSTALLING }
data class PhoneAgentProgress(val stage: PhoneSetupStage, val message: String)

interface PhoneAgentRuntime : RuntimeBridge {
    val capabilities: Set<AgentCapability> get() = setOf(AgentCapability.RESUME)
    val supportsSetupCancellation: Boolean get() = false
    val diagnosticsFiles: List<String> get() = emptyList()
    suspend fun discoverModels(): List<Pair<String,String>> = emptyList()
    fun selectModel(key: String) {}
    fun selectedModel(): String? = null
    fun configureProjectRoot(id: String, root: String)
    fun installed(): Boolean
    suspend fun install(progress: (PhoneAgentProgress) -> Unit)
}

interface PhoneAgentDescription {
    val id: String
    val name: String
    val description: String
    val loginLabel: String
    val requiresKey: Boolean
}

object PhoneAgents {
    val all: List<PhoneAgentDescription> = PhoneClis.all + object : PhoneAgentDescription {
        override val id = "mimo"
        override val name = "MiMo Code"
        override val description = "Xiaomi coding agent in your phone workspace"
        override val loginLabel = "Anthropic API key"
        override val requiresKey = true
    }
}
