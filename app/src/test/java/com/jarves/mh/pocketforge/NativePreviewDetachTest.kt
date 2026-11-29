package com.jarves.mh.pocketforge

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Exercise the production C session helper on Linux, including terminal-group cleanup. */
class NativePreviewDetachTest {
    @Test fun previewSurvivesTerminalGroupKillAndHasItsOwnSession() {
        assumeTrue(System.getProperty("os.name").lowercase().contains("linux"))
        val cc = runCatching { ProcessBuilder("cc", "--version").start().waitFor() == 0 }.getOrDefault(false)
        assumeTrue("Host C compiler needed for native detach regression", cc)
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .first { File(it, "app/src/main/cpp/pocket_spawn.c").exists() }
        val jdk = File(System.getProperty("java.home"))
        assumeTrue(File(jdk, "include/jni.h").exists())
        val dir = Files.createTempDirectory("preview-native").toFile()
        try {
            val harness = File(dir, "detach.c")
            harness.writeText("""
                #include "${File(root, "app/src/main/cpp/pocket_spawn.c").absolutePath}"
                int main(void) {
                    int pipefd[2]; if (pipe(pipefd)) return 1;
                    pid_t terminal = fork();
                    if (!terminal) { close(pipefd[0]); if (configure_runtime_session(0, 0)) _exit(2); write(pipefd[1], "t", 1); for (;;) pause(); }
                    char ready; read(pipefd[0], &ready, 1);
                    pid_t preview = fork();
                    if (!preview) { close(pipefd[0]); if (configure_runtime_session(0, 1)) _exit(3); write(pipefd[1], "p", 1); for (;;) pause(); }
                    read(pipefd[0], &ready, 1);
                    int ok = getpgid(preview) == preview && getsid(preview) == preview;
                    kill(-terminal, SIGKILL); waitpid(terminal, NULL, 0);
                    ok = ok && kill(preview, 0) == 0;
                    kill(-preview, SIGKILL); waitpid(preview, NULL, 0);
                    return ok ? 0 : 4;
                }
            """.trimIndent())
            val compile = ProcessBuilder("cc", "-I${File(jdk, "include")}", "-I${File(jdk, "include/linux")}", harness.path, "-o", File(dir, "detach").path).redirectErrorStream(true).start()
            val output = compile.inputStream.bufferedReader().readText()
            assertEquals(output, 0, compile.waitFor())
            val test = ProcessBuilder(File(dir, "detach").path).start()
            assertTrue("Detach harness timed out", test.waitFor(10, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(0, test.exitValue())
        } finally { dir.deleteRecursively() }
    }
}
