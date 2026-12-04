package com.jarves.mh.ui

import org.junit.Assert.*
import org.junit.Test

class ComposerCommandsTest {
    @Test fun slashFiltersOnlyKnownAppShortcuts() {
        assertEquals(ComposerCommands.all,ComposerCommands.matches("/"))
        assertEquals(listOf("review"),ComposerCommands.matches("/REV").map {it.name})
        assertTrue(ComposerCommands.matches("/unknown").isEmpty())
        assertNull(ComposerCommands.query("Please review /path"));assertNull(ComposerCommands.query("/review\nmore"))
    }
    @Test fun expansionPreservesUserDetailsAndNeverPretendsToRunNativeCommands() {
        val command=ComposerCommands.all.single {it.name=="test"}
        assertEquals(command.instruction+"\n\nFocus on the auth module",ComposerCommands.expand(command,"/te Focus on the auth module"))
        assertEquals(command.instruction+"\n\nKeep tabs",ComposerCommands.expand(command,"/test\tKeep tabs"))
        assertEquals(command.instruction+"\n\n",ComposerCommands.expand(command,"/test"))
    }
}
