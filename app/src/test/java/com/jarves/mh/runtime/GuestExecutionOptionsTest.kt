package com.jarves.mh.runtime

import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

class GuestExecutionOptionsTest {
    private lateinit var root: File
    @Before fun setup() {root=Files.createTempDirectory("mh-bindings-").toFile()}
    @After fun cleanup() {root.deleteRecursively()}
    private fun git(at: File,vararg args: String) {
        val process=ProcessBuilder(listOf("git")+args).directory(at).redirectErrorStream(true).apply {
            environment()["GIT_CONFIG_GLOBAL"]="/dev/null";environment()["GIT_CONFIG_SYSTEM"]="/dev/null"
        }.start()
        val output=process.inputStream.bufferedReader().readText();assertEquals(output,0,process.waitFor())
    }
    @Test fun linkedSourceIncludesCommonMetadataAtItsExactAbsolutePath() {
        val original=File(root,"original").apply {mkdirs()};val linked=File(root,"linked");val children=File(root,"children").apply {mkdirs()}
        git(original,"init","--initial-branch=dev")
        git(original,"-c","user.name=Test","-c","user.email=test@example.invalid","commit","--allow-empty","-m","Initial")
        git(original,"worktree","add","-b","linked","--",linked.path,"HEAD")
        val bindings=worktreeGuestBindings(linked,children)
        assertTrue(bindings.contains(File(original,".git").canonicalFile))
        assertTrue(bindings.contains(linked.canonicalFile));assertTrue(bindings.contains(children.canonicalFile))
        assertEquals(bindings,checkedGuestBindings(bindings))
    }
    @Test fun invalidMountsAndMissingMetadataFailBeforeProcessLaunch() {
        val missing=File(root,"missing");val file=File(root,"file").apply {writeText("Data")}
        listOf(File("/"),missing,file,File(root,"has:colon").apply {mkdirs()}).forEach {binding ->
            assertThrows(IllegalArgumentException::class.java) {checkedGuestBindings(listOf(binding))}
        }
        assertThrows(IllegalArgumentException::class.java) {worktreeGuestBindings(root,root)}
        assertEquals("Data",file.readText())
    }
    @Test fun logNamesAreUniqueAndNeverAcceptPathOrOptionInjection() {
        assertThrows(IllegalArgumentException::class.java) {GuestExecutionOptions(ownsForeground=false)}
        assertNotEquals(GuestExecutionOptions("task-1").logName("mimo-server.log"),GuestExecutionOptions("task-2").logName("mimo-server.log"))
        listOf("../escape","--option","UPPER","task\nnext").forEach {id ->
            assertThrows(IllegalArgumentException::class.java) {GuestExecutionOptions(id)}
        }
    }
}
