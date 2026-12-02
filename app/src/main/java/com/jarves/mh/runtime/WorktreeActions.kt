package com.jarves.mh.runtime

import java.io.File

/** Argument-array git worktrees. A failure always retains the working files for recovery. */
internal class WorktreeActions(
    private val repository: File,
    private val worktrees: File,
    private val execute: (File, List<String>) -> RepositoryCommandResult,
) {
    data class Source(val head: String, val branch: String)
    data class TaskTree(val path: File, val branch: String, val source: Source)
    private fun git(at: File = repository, vararg args: String): String {
        val result=execute(at,listOf("git")+args)
        check(result.exit==0) {"Git could not complete the worktree operation. Review the workspace and retry."}
        return result.output.trim()
    }
    private fun merging(): Boolean {
        val path=git(repository,"rev-parse","--git-path","MERGE_HEAD")
        return (if(File(path).isAbsolute) File(path) else File(repository,path)).exists()
    }
    fun mergePending(): Boolean = merging()
    fun source(): Source {
        requireClean()
        return Source(git(repository,"rev-parse","HEAD"),git(repository,"symbolic-ref","--short","HEAD"))
    }
    fun requireClean() {
        git(repository,"rev-parse","--is-inside-work-tree")
        check(git(repository,"status","--porcelain").isBlank()) {"Commit or review this project’s changes before starting or merging parallel work."}
        check(!merging()) {"Finish or abort the existing merge first."}
    }
    fun create(run: String, task: Int, origin: Source): TaskTree {
        require(run.matches(Regex("[a-z0-9][a-z0-9-]{0,63}")) && task in 1..3)
        requireClean()
        check(origin==source()) {"The source branch changed. Review it and start a new parallel run."}
        val path=File(worktrees,"$run/task-$task").canonicalFile
        check(path.toPath().startsWith(worktrees.canonicalFile.toPath()) && !path.exists()) {"A worktree already exists here. Review the retained run before retrying."}
        path.parentFile!!.mkdirs()
        val branch="mh/subagents/$run/task-$task"
        git(repository,"worktree","add","--no-track","-b",branch,"--",path.path,origin.head)
        return TaskTree(path,branch,origin)
    }
    private fun validate(tree: TaskTree) {
        require(tree.path.canonicalFile.toPath().startsWith(worktrees.canonicalFile.toPath()) && tree.path.canonicalFile!=worktrees.canonicalFile)
        require(tree.branch.matches(Regex("mh/subagents/[a-z0-9][a-z0-9-]{0,63}/task-[1-3]")))
        check(git(tree.path,"symbolic-ref","--short","HEAD")==tree.branch) {"The subagent branch changed. Review it before continuing."}
    }
    fun diff(tree: TaskTree): String {
        validate(tree)
        val tracked=git(tree.path,"diff","--no-ext-diff","--no-textconv","HEAD")
        val listed=execute(tree.path,listOf("git","ls-files","--others","--exclude-standard","-z"))
        check(listed.exit==0) {"Couldn’t inspect new files. Review the task terminal before committing."}
        val untracked=listed.output.split('\u0000').filter {it.isNotEmpty()}
        return buildString {
            append(tracked.take(256_000))
            append("\nUntracked and changed paths:\n");append(git(tree.path,"status","--short").take(64_000))
            untracked.forEach {name ->
                if(length>=512_000)return@forEach
                val file=File(tree.path,name)
                append("\n--- New file: ");append(name);append(" ---\n")
                if(java.nio.file.Files.isSymbolicLink(file.toPath()) || !file.canonicalFile.toPath().startsWith(tree.path.canonicalFile.toPath())) {
                    append("Symbolic link or external path · inspect in the terminal before committing.\n")
                } else if(!file.isFile || file.length()>64_000) {
                    append("Large or nonregular file · inspect in the terminal before committing.\n")
                } else {
                    val bytes=file.readBytes()
                    if(bytes.any {it==0.toByte()})append("Binary file · inspect in the terminal before committing.\n")
                    else append(String(bytes,Charsets.UTF_8))
                }
            }
            if(tracked.length>256_000 || length>=512_000)append("\nPreview limit reached. Inspect the complete worktree in the terminal before committing.\n")
        }
    }
    /** Explicit review action: stage and commit every changed/untracked file in this task only. */
    fun commit(tree: TaskTree): String {
        validate(tree)
        check(git(tree.path,"diff","--name-only","--diff-filter=U").isBlank()) {"Resolve and stage this worktree’s conflicts before committing."}
        git(tree.path,"add","--all")
        val staged=execute(tree.path,listOf("git","diff","--cached","--quiet"))
        check(staged.exit in setOf(0,1)) {"Couldn’t inspect staged changes."}
        if(staged.exit==1) git(tree.path,"commit","-m","Subagent report: ${tree.branch}")
        return git(tree.path,"rev-parse","HEAD")
    }
    private fun requireTarget(tree: TaskTree) {
        check(git(repository,"symbolic-ref","--short","HEAD")==tree.source.branch) {"Return to ${tree.source.branch} before merging this report."}
    }
    /** Leaves a normal uncommitted merge for review. Conflicts remain intact; no force/reset. */
    fun prepareMerge(tree: TaskTree): RepositoryCommandResult {
        validate(tree);requireClean();requireTarget(tree)
        check(git(tree.path,"status","--porcelain").isBlank()) {"Commit the subagent’s changes before merging."}
        return execute(repository,listOf("git","merge","--no-ff","--no-commit",tree.branch))
    }
    fun finishMerge(tree: TaskTree): String {
        validate(tree);requireTarget(tree)
        check(merging()) {"There is no pending merge to commit."}
        check(git(repository,"diff","--name-only","--diff-filter=U").isBlank()) {"Resolve and stage merge conflicts before committing."}
        git(repository,"commit","-m","Merge reviewed subagent ${tree.branch}")
        return git(repository,"rev-parse","HEAD")
    }
    fun abortMerge(tree: TaskTree) { requireTarget(tree);check(merging());git(repository,"merge","--abort") }
}
