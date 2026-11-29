package com.jarves.mh.pocketforge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkerPayloadTest {
    @Test fun resolvesOnlyNativeIdFromCurrentRegistry() {
        val project = com.jarves.mh.model.Project(id = "native-id", name = "App", slug = "app", rootPath = "frontend", description = "", language = "")
        assertSame(project, resolveWorkerProject(listOf(project), "native-id"))
        val changed = project.copy(slug = "new-app", rootPath = "web")
        assertEquals("web", resolveWorkerProject(listOf(changed), "native-id").rootPath)
        for (id in listOf("app", "/workspace/app", "missing")) {
            try { resolveWorkerProject(listOf(project), id); fail(id) }
            catch (error: WorkerFailure) { assertEquals("PROJECT_NOT_FOUND", error.code) }
        }
    }
    @Test fun rejectsCwdCredentialsUnknownOperationsAndBadTypes() {
        val invalid = listOf(
            """{"operation":"terminal","projectId":"native-id","command":"pwd","cwd":"/workspace/other"}""",
            """{"operation":"agent.start","projectId":"native-id","prompt":"hello","token":"secret"}""",
            """{"operation":"scan"}""",
            """{"operation":"build","projectId":"native-id"}""",
            """{"operation":"terminal","projectId":"native-id","command":"pwd","timeoutMs":"1000"}""",
            """{"operation":"preview.start","projectId":"native-id","command":"npm start","port":80}""",
            """{"operation":"files.write","projectId":"native-id","path":"a.txt"}""",
        )
        invalid.forEach { raw ->
            try { validateWorkerPayload(JSONObject(raw)); fail(raw) }
            catch (error: WorkerFailure) { assertEquals("INVALID_INPUT", error.code) }
        }
    }
    @Test fun oversizedPayloadIsRejectedAndResultArraysAreTruncated() {
        val payload = JSONObject().put("operation", "files.write").put("projectId", "native-id").put("path", "large.txt").put("content", "x".repeat(1200001))
        try { validateWorkerPayload(payload); fail("oversized payload") }
        catch (error: WorkerFailure) { assertEquals("INVALID_INPUT", error.code) }
        val files = org.json.JSONArray()
        repeat(3000) { files.put(JSONObject().put("path", "x".repeat(1000))) }
        val bounded = boundWorkerResult(JSONObject().put("files", files))
        assertTrue(bounded.getBoolean("truncated"))
        assertTrue(bounded.toString().toByteArray().size < 2000000)
        assertTrue(bounded.getJSONArray("files").length() < 3000)
    }
    @Test fun acceptsNativeIdentityAndEmptyFileContent() {
        validateWorkerPayload(JSONObject("""{"operation":"files.write","projectId":"native-id","path":"empty.txt","content":""}"""))
        validateWorkerPayload(JSONObject("""{"operation":"preview.request","projectId":"native-id","path":"index.html"}"""))
        validateWorkerPayload(JSONObject("""{"operation":"build","projectId":"native-id","command":"./gradlew assembleDebug","timeoutMs":600000}"""))
    }
}
