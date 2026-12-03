package com.jarves.mh.runtime

/** Commands are argument arrays; no repository name or branch is interpolated into a shell. */
data class RepositoryBranchState(val current: String, val branches: List<String>, val dirty: Boolean)
data class RepositoryCommandResult(val exit: Int, val output: String)
class RepositoryActions(private val execute: (List<String>) -> RepositoryCommandResult) {
    private fun git(vararg args: String): String {
        val result=execute(listOf("git")+args)
        check(result.exit==0) { "Git could not complete this operation. Inspect your workspace and retry." }
        return result.output.trim()
    }
    fun inspect(): RepositoryBranchState {
        git("rev-parse","--is-inside-work-tree")
        val current=execute(listOf("git","symbolic-ref","--quiet","--short","HEAD")).let {
            if(it.exit==0) it.output.trim() else "Detached · "+git("rev-parse","--short","HEAD")
        }
        val branches=git("for-each-ref","--format=%(refname:short)","refs/heads","refs/remotes/origin")
            .lineSequence().filter {it.isNotBlank() && it!="origin/HEAD"}.distinct().toList()
        return RepositoryBranchState(current,branches,git("status","--porcelain").isNotBlank())
    }
    fun switch(branch: String, create: Boolean=false): RepositoryBranchState {
        require(branch.isNotBlank() && !branch.startsWith("-")) {"Choose a valid branch name."}
        check(!inspect().dirty) {"Your workspace has uncommitted changes. Commit or review them before switching branches."}
        if(create) {
            git("check-ref-format","--branch",branch)
            git("switch","--create",branch)
        } else {
            val branches=inspect().branches
            require(branch in branches) {"That branch is no longer available. Refresh branches."}
            if(branch.startsWith("origin/") && branch.removePrefix("origin/") !in branches)
                git("switch","--track",branch)
            else git("switch","--",if(branch.startsWith("origin/")) branch.removePrefix("origin/") else branch)
        }
        return inspect()
    }
}
