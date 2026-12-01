package com.jarves.mh.runtime

import org.junit.Test
import org.junit.Assert.*

class PhoneCliTest {
    @Test fun guestLaunchKeepsPromptOneArgumentAndCredentialsOutOfCommand() {
        PhoneClis.all.forEach { cli ->
            val prompt="fix files; $(not-a-command)\nthen test"
            val args=cli.command(prompt)
            assertTrue(args.first().startsWith("/opt/mh-agents/${cli.id}/"))
            assertEquals(prompt,args.last())
            assertFalse(args.joinToString().contains("a-secret"))
            assertTrue(cli.environment("a-secret").values.contains("a-secret"))
            assertTrue(args.contains(if(cli.id=="pi") "--print" else if(cli.id=="copilot") "--silent" else if(cli.id=="crush") "run" else "-p"))
        }
    }
    @Test fun eachAdapterHasFullRegistryTokenScope() {
        PhoneClis.all.forEach { assertTrue(it.id in com.jarves.mh.capabilities.AgentToolAccess.harnesses) }
        val tokens=PhoneClis.all.map { com.jarves.mh.capabilities.AgentToolAccess.scopedToken("test-secret",it.id) }
        assertEquals(tokens.size,tokens.distinct().size)
    }
}
