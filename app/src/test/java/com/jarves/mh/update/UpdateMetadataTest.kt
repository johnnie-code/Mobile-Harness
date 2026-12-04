package com.jarves.mh.update

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdateMetadataTest {
    private val url = "https://github.com/johnnie-code/Mobile-Harness/releases/download/v1.0.30/kage.apk"
    private fun manifest(code: Long = 31): JSONObject = JSONObject().apply {
        put("versionName", "1.0.30"); put("versionCode", code)
        put("artifacts", JSONObject().put("online", JSONObject().apply {
            put("url", url); put("sizeBytes", 123); put("sha256", "a".repeat(64))
        }))
    }

    @Test fun versionsUseLongComparisonWithoutOverflow() {
        assertFalse(UpdateMetadata.newer(30, 30))
        assertFalse(UpdateMetadata.newer(29, 30))
        assertTrue(UpdateMetadata.newer(31, 30))
        assertFalse(UpdateMetadata.newer(0, -1))
        assertFalse(UpdateMetadata.newer(Long.MIN_VALUE, 30))
        assertTrue(UpdateMetadata.newer(Long.MAX_VALUE, Int.MAX_VALUE.toLong()))
        assertFalse(UpdateMetadata.newer(Long.MAX_VALUE, Long.MAX_VALUE))
    }

    @Test fun parsesExistingArtifactsSchemaAndDurableSchema() {
        val info = UpdateMetadata.parse(manifest().toString(), "online", 30)!!
        assertEquals(url, info.apkUrl)
        assertEquals(123L, info.sizeBytes)
        assertEquals(info, UpdateMetadata.parse(UpdateMetadata.encode(info), "online", 30))
        assertNull(UpdateMetadata.parse(manifest(30).toString(), "online", 30))
        assertNull(UpdateMetadata.parse(manifest(29).toString(), "online", 30))
    }

    @Test fun rejectsMalformedMetadataAndMissingFlavor() {
        assertThrows(Exception::class.java) { UpdateMetadata.parse("{", "online", 30) }
        for (value in listOf<Any>(0, -1, 31.5, "31", "9223372036854775808")) {
            assertThrows(Exception::class.java) {
                UpdateMetadata.parse(manifest().put("versionCode", value).toString(), "online", 30)
            }
        }
        assertThrows(Exception::class.java) { UpdateMetadata.parse(manifest().toString(), "offline", 30) }
        for (hash in listOf("", "abc", "g".repeat(64))) {
            val json = manifest()
            json.getJSONObject("artifacts").getJSONObject("online").put("sha256", hash)
            assertThrows(Exception::class.java) { UpdateMetadata.parse(json.toString(), "online", 30) }
        }
    }

    @Test fun rejectsNonHttpsAndOtherPublishers() {
        for (bad in listOf(url.replace("https:", "http:"), url.replace("johnnie-code", "techjarves"),
            url.replace("github.com", "github.com.evil.test"), url.replace("github.com", "user@github.com"),
            "$url?redirect=other", url.replace("/download/", "/%2e%2e/"))) {
            val json = manifest()
            json.getJSONObject("artifacts").getJSONObject("online").put("url", bad)
            assertThrows(Exception::class.java) { UpdateMetadata.parse(json.toString(), "online", 30) }
            assertThrows(Exception::class.java) { UpdateMetadata.requireOwnedUrl(bad) }
        }
    }
}
