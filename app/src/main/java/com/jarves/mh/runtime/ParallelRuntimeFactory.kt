package com.jarves.mh.runtime

import android.content.Context
import com.jarves.mh.data.ApiKeyVault
import com.jarves.mh.model.ProviderKind
import java.io.File
import java.util.concurrent.TimeUnit

/** Same RuntimeBridge protocol as chat, with one independent instance/checkpoint/log per child. */
internal class ParallelRuntimeFactory(private val context: Context, private val repository: File, private val sourceProjectId: String) {
    private val trees=File(context.filesDir,"workspaces/parallel").apply {mkdirs()}
    private val vault=ApiKeyVault(context)
    fun bridge(task: ParallelTask): RuntimeBridge {
        val bindings=worktreeGuestBindings(repository,trees)
        val review=ClaudeRuntimeBridge(context) {profile -> vault.get(profile.kind.name)}
        review.configureProjectRoot(task.projectId,"")
        val preferences=context.getSharedPreferences("parallel-agent-conversations",Context.MODE_PRIVATE)
        return MimoRuntimeBridge(context,
            {vault.get("phone-agent:mimo") ?: vault.get(ProviderKind.ANTHROPIC.name)},review,
            conversation={preferences.getString(it,null)},
            saveConversation={id,remote -> preferences.edit().putString(id,remote).apply()},
            execution=GuestExecutionOptions(task.id,bindings,ownsForeground=false,instructionProjectId=sourceProjectId))
            .also {it.configureProjectRoot(task.projectId,"")}
    }
    fun worktrees()=WorktreeActions(repository,trees,::execute)
    private fun execute(at: File,args: List<String>): RepositoryCommandResult {
        val installer=RuntimeInstaller(context);val runtime=installer.installedRuntime()
        val bindings=worktreeGuestBindings(repository,trees)
        val cwd=at.canonicalFile
        require(cwd.toPath().startsWith(repository.canonicalFile.toPath()) || cwd.toPath().startsWith(trees.canonicalFile.toPath()))
        require(args.firstOrNull()=="git")
        val log=File(context.cacheDir,"parallel-git-${System.nanoTime()}.log")
        // Use exact mounted absolute paths so Git never records an ephemeral /workspace alias.
        val process=installer.process(runtime.proot,runtime.rootfs,repository,mapOf("GIT_TERMINAL_PROMPT" to "0"),
            listOf("git","-C",cwd.path)+args.drop(1),outputFile=log,additionalBindings=bindings)
        return try {
            check(process.waitFor(45,TimeUnit.SECONDS)) {"Git timed out. Review the retained worktrees and retry."}
            check(log.length()<=256*1024) {"Git output exceeds the board preview limit. Inspect this worktree in the terminal before retrying."}
            RepositoryCommandResult(process.exitValue(),log.readTailText(256*1024))
        } finally {if(process.isAlive)process.destroyForcibly();log.delete()}
    }
}
