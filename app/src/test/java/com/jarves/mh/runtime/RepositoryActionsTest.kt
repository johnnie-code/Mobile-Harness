package com.jarves.mh.runtime

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class RepositoryActionsTest {
    private fun repo(test: (RepositoryActions, java.io.File) -> Unit) {
        val root=Files.createTempDirectory("kage-git").toFile()
        fun execute(args: List<String>): RepositoryCommandResult {
            val p=ProcessBuilder(args).directory(root).redirectErrorStream(true).start()
            val out=p.inputStream.bufferedReader().readText();return RepositoryCommandResult(p.waitFor(),out)
        }
        try {
            check(execute(listOf("git","init","-b","base")).exit==0)
            execute(listOf("git","config","user.email","fixture@example.test"));execute(listOf("git","config","user.name","Fixture"))
            execute(listOf("git","commit","--allow-empty","-m","initial"))
            test(RepositoryActions(::execute),root)
        } finally {root.deleteRecursively()}
    }
    @Test fun createsFromCurrentHeadAndSwitchesBack() = repo {actions,_ ->
        assertEquals("base",actions.inspect().current)
        assertEquals("feature/phone",actions.switch("feature/phone",true).current)
        assertEquals("base",actions.switch("base").current)
    }
    @Test fun dirtyFilesPreventBranchChangeWithoutDiscardingWork() = repo {actions,root ->
        root.resolve("unsaved.txt").writeText("keep me")
        try {actions.switch("new",true);fail("Expected refusal")} catch(_:IllegalStateException) {}
        assertEquals("base",actions.inspect().current)
        assertEquals("keep me",root.resolve("unsaved.txt").readText())
    }
    @Test fun optionAndUnknownBranchCannotBecomeGitArguments() = repo {actions,_ ->
        for(branch in listOf("--orphan","not-present")) {
            try {actions.switch(branch);fail("Expected refusal")} catch(_:IllegalArgumentException) {}
        }
        assertEquals("base",actions.inspect().current)
    }
}
