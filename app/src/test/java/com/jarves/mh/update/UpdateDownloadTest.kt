package com.jarves.mh.update

import java.io.File
import java.io.IOException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateDownloadTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer(); server.start() }
    @After fun stop() { server.shutdown() }

    private fun info(body: String): AppUpdateInfo {
        val source = temporary.newFile().apply { writeText(body) }
        return AppUpdateInfo(31, "1.0.30", server.url("/app.apk").toString(),
            UpdateIntegrity.sha256(source), source.length(), "")
    }

    @Test fun checksumAndSignerSetsMustMatch() {
        val file = temporary.newFile().apply { writeText("abc") }
        val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertTrue(UpdateIntegrity.matches(file, 3, hash))
        assertFalse(UpdateIntegrity.matches(file, 3, "0".repeat(64)))
        assertFalse(UpdateIntegrity.matches(file, 4, hash))
        assertTrue(UpdateIntegrity.sameSigners(setOf("a", "b"), setOf("b", "a")))
        assertFalse(UpdateIntegrity.sameSigners(setOf("a"), setOf("b")))
        assertFalse(UpdateIntegrity.sameSigners(emptySet(), emptySet()))
        assertFalse(UpdateIntegrity.sameSigners(setOf("a"), setOf("a", "b")))
    }

    @Test fun resumesWithRangeAndRestartsWhenRangeIgnored() {
        val partial = temporary.newFile().apply { writeText("abc") }
        server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 3-5/6").setBody("def"))
        UpdateTransfer().download(server.url("/apk").toString(), partial, 6) { _, _ -> }
        assertEquals("bytes=3-", server.takeRequest().getHeader("Range"))
        assertEquals("abcdef", partial.readText())
        partial.writeText("abc")
        server.enqueue(MockResponse().setBody("abcdef"))
        UpdateTransfer().download(server.url("/apk").toString(), partial, 6) { _, _ -> }
        assertEquals("abcdef", partial.readText())
    }

    @Test fun interruptedDownloadRetainsPartialAndRetryResumes() {
        val body = "a".repeat(128 * 1024)
        val partial = temporary.newFile()
        server.enqueue(MockResponse().setBody(body).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        assertThrows(IOException::class.java) {
            UpdateTransfer().download(server.url("/apk").toString(), partial, body.length.toLong()) { _, _ -> }
        }
        server.takeRequest()
        val offset = partial.length()
        assertTrue(offset > 0 && offset < body.length)
        server.enqueue(MockResponse().setResponseCode(206)
            .setHeader("Content-Range", "bytes $offset-${body.length - 1}/${body.length}")
            .setBody(body.substring(offset.toInt())))
        UpdateTransfer().download(server.url("/apk").toString(), partial, body.length.toLong()) { _, _ -> }
        assertEquals("bytes=$offset-", server.takeRequest().getHeader("Range"))
        assertEquals(body, partial.readText())
    }

    @Test fun invalidRangeAndInsecureRedirectAreRejected() {
        val partial = temporary.newFile().apply { writeText("abc") }
        server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-2/6").setBody("def"))
        assertThrows(IllegalArgumentException::class.java) {
            UpdateTransfer().download(server.url("/apk").toString(), partial, 6) { _, _ -> }
        }
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://example.com/apk"))
        assertThrows(IllegalArgumentException::class.java) { UpdateTransfer().get(server.url("/apk").toString()) }
    }

    @Test fun verifiedApkIsNotDownloadedAgainAcrossStoreInstances() {
        val body = "signed-apk-fixture"
        val info = info(body)
        val directory = temporary.newFolder()
        var verifications = 0
        val verifier: (File, Long) -> Unit = { _, version -> assertEquals(31L, version); verifications++ }
        server.enqueue(MockResponse().setBody(body))
        val first = UpdateDownloadStore(directory, "online", verifyApk = verifier).download(info) { _, _ -> }
        val second = UpdateDownloadStore(directory, "online", verifyApk = verifier).download(info) { _, _ -> }
        assertEquals(first, second)
        assertEquals(1, server.requestCount)
        assertEquals(2, verifications)
    }

    @Test fun badChecksumOrSignerDeletesApkAndPartial() {
        val body = "bad-apk"
        val info = info(body)
        val directory = temporary.newFolder()
        server.enqueue(MockResponse().setBody(body))
        val store = UpdateDownloadStore(directory, "online", verifyApk = { _, _ -> error("Signer mismatch") })
        assertThrows(IllegalStateException::class.java) { store.download(info) { _, _ -> } }
        assertTrue(directory.listFiles()!!.isEmpty())
        server.enqueue(MockResponse().setBody(body))
        assertThrows(IllegalArgumentException::class.java) { store.download(info.copy(sha256 = "0".repeat(64))) { _, _ -> } }
        assertTrue(directory.listFiles()!!.isEmpty())
    }
    @Test fun progressUsesContentLengthAndExactTransferredBytes() {
        val partial = temporary.newFile()
        val values = mutableListOf<Pair<Long,Long>>()
        server.enqueue(MockResponse().setBody("a".repeat(200_000)))
        UpdateTransfer().download(server.url("/apk").toString(),partial,200_000) { bytes,total -> values.add(bytes to total) }
        assertEquals(0L to 200_000L, values.first())
        assertEquals(200_000L to 200_000L, values.last())
        assertTrue(values.size > 2)
        assertTrue(values.zipWithNext().all { (a,b) -> b.first > a.first && b.second == 200_000L })
        assertEquals(200_000L,partial.length())
    }

    @Test fun missingOrDisagreeingContentLengthCannotPretendToBeDeterminate() {
        for(response in listOf(MockResponse().setBody("abc"), MockResponse().setChunkedBody("abcdef",2))) {
            server.enqueue(response)
            assertThrows(IllegalArgumentException::class.java) {
                UpdateTransfer().download(server.url("/apk").toString(),temporary.newFile(),6) { _,_ -> fail("Must reject headers before reporting progress") }
            }
        }
    }

    @Test fun cancelClosesAnActiveResponseAndRetryResumes() {
        val partial = temporary.newFile()
        val cancelled = UpdateCancellation()
        val body = "a".repeat(200_000)
        server.enqueue(MockResponse().setBody(body).throttleBody(8192, 10, java.util.concurrent.TimeUnit.MILLISECONDS))
        assertThrows(IOException::class.java) {
            UpdateTransfer().download(server.url("/apk").toString(),partial,body.length.toLong(),cancelled) { bytes,_ -> if(bytes>0)cancelled.cancel() }
        }
        server.takeRequest()
        val offset = partial.length()
        assertTrue(offset in 1 until body.length.toLong())
        server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range","bytes $offset-${body.length-1}/${body.length}").setBody(body.substring(offset.toInt())))
        UpdateTransfer().download(server.url("/apk").toString(),partial,body.length.toLong()) { _,_ -> }
        assertEquals(body,partial.readText())
    }

    @Test fun installationCacheLookupNeverStartsAnotherTransfer() {
        val body = "apk-ready-for-install"
        val info = info(body)
        val store = UpdateDownloadStore(temporary.newFolder(),"online",verifyApk={_,_->})
        assertNull(store.verifiedFile(info))
        assertEquals(0,server.requestCount)
        server.enqueue(MockResponse().setBody(body))
        val file = store.download(info) { _,_ -> }
        assertEquals(file,store.verifiedFile(info))
        assertEquals(1,server.requestCount)
        file.writeText("corrupted")
        assertNull(store.verifiedFile(info))
        assertEquals(1,server.requestCount)
    }

}
