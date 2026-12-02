package com.jarves.mh.runtime

import java.io.File

/** A coordinator may own foreground lifetime while each child keeps its own process/log/worktree. */
data class GuestExecutionOptions(
    val taskId: String? = null,
    val additionalBindings: List<File> = emptyList(),
    val ownsForeground: Boolean = true,
    val instructionProjectId: String? = null,
) {
    init {
        require(taskId==null || taskId.matches(Regex("[a-z0-9][a-z0-9-]{0,79}")))
        require(ownsForeground || taskId!=null) {"A coordinated task needs its own log identity"}
    }
    fun logName(default: String): String = if(taskId==null) default else "${default.removeSuffix(".log")}-$taskId.log"
}

/** Worktree .git files contain absolute metadata paths; those exact paths must exist in the guest. */
internal fun worktreeGuestBindings(repository: File, worktrees: File): List<File> {
    val base=repository.canonicalFile
    val marker=File(base,".git")
    val git=if(marker.isDirectory) marker.canonicalFile else {
        require(marker.isFile && marker.length()<=8192) {"This project has no readable Git metadata."}
        val value=marker.readText().trim()
        require(value.startsWith("gitdir: ")) {"This project’s Git metadata is not supported."}
        File(value.removePrefix("gitdir: ")).let {if(it.isAbsolute) it else File(base,it.path)}.canonicalFile
    }
    val common=File(git,"commondir").let { file ->
        if(!file.exists()) git else {
            require(file.isFile && file.length()<=8192)
            File(file.readText().trim()).let {if(it.isAbsolute) it else File(git,it.path)}.canonicalFile
        }
    }
    require(common.isDirectory) {"The shared Git metadata is missing. Repair the project before running subagents."}
    return (listOf(base,worktrees.canonicalFile)+listOf(common).filterNot {it.toPath().startsWith(base.toPath())}).distinct()
}

internal fun checkedGuestBindings(bindings: List<File>): List<File> = bindings.map {it.canonicalFile}.distinct().onEach {
    require(it.isDirectory && it.parentFile!=null && ':' !in it.path && '\n' !in it.path && it.path !in setOf("/dev","/proc","/sys")) {"Invalid worktree mount."}
}
