package com.jarves.mh.runtime

import com.jarves.mh.model.*
import org.junit.Assert.*
import org.junit.Test

class RestoredOpenCodeGoTest {
    @Test fun originalGoRouteAndStableSession() {
        val profile = ProviderProfile(ProviderKind.OPENCODE_GO)
        val route = DshRouteMapper.forProfile(profile)
        assertEquals("opencode-go", route.name)
        assertEquals("anthropic-messages", route.custom?.api)
        assertEquals("https://opencode.ai/inference/go/anthropic", route.custom?.baseUrl)
        assertEquals("ses_abc123", withOpenCodeGoSession(route, profile, "abc-123").headers["x-opencode-session"])
        assertEquals(withOpenCodeGoSession(route, profile, "abc-123"), withOpenCodeGoSession(route, profile, "abc-123"))
    }
    @Test fun unrelatedRouteRemainsUnchanged() {
        val profile = ProviderProfile(ProviderKind.ANTHROPIC)
        val route = DshRouteMapper.forProfile(profile)
        assertSame(route, withOpenCodeGoSession(route, profile, "abc-123"))
        assertTrue(route.headers.isEmpty())
    }
    @Test fun customGoEndpointAlsoGetsOriginalSessionHeader() {
        val profile = ProviderProfile(ProviderKind.CUSTOM, baseUrl="https://opencode.ai/inference/go/anthropic")
        val route = withOpenCodeGoSession(DshRouteMapper.forProfile(profile), profile, "abc-123")
        assertEquals("ses_abc123", route.headers["x-opencode-session"])
    }
}
