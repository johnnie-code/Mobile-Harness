package com.jarves.mh.plans

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ChatPlanTest {
    @Test fun editsAndManualCheckmarksInvalidateApproval() {
        val plan=ChatPlan(listOf(PlanStep("Inspect"))).approve()
        assertTrue(plan.approved)
        assertFalse(plan.edit(listOf(PlanStep("Inspect",true))).approved)
        assertFalse(plan.edit(listOf(PlanStep("Implement"))).approved)
        assertTrue(plan.edit(plan.steps).approved)
    }
    @Test fun importRequiresExplicitMarkdownAndNeverApproves() {
        val plan=ChatPlan.fromMarkdown("Some prose\n- [ ] Inspect\n* [x] Tested\nAgent exited successfully")
        assertEquals(listOf(PlanStep("Inspect"),PlanStep("Tested",true)),plan.steps)
        assertFalse(plan.approved)
        assertThrows(IllegalArgumentException::class.java) {ChatPlan.fromMarkdown("Agent exited successfully")}
    }
    @Test fun emptyOrOversizedPlansCannotApprove() {
        assertThrows(IllegalArgumentException::class.java) {ChatPlan().approve()}
        assertThrows(IllegalArgumentException::class.java) {ChatPlan(List(101) {PlanStep("a")}).approve()}
        assertThrows(IllegalArgumentException::class.java) {ChatPlan(listOf(PlanStep(" "))).approve()}
    }
    @Test fun savedApprovalAndCompletionRoundTripExactly() {
        val plan=ChatPlan(listOf(PlanStep("Inspect \"file\"\nwith newline",true),PlanStep("Test"))).approve()
        assertEquals(plan,ChatPlan.decode(plan.encode()))
        assertEquals(ChatPlan(),ChatPlan.decode(""))
    }
    @Test fun corruptedSavedPlanIsNotSilentlyDiscarded() {
        assertThrows(Exception::class.java) {ChatPlan.decode("broken")}
        assertThrows(IllegalArgumentException::class.java) {ChatPlan.decode("""{"steps":[],"approved":true}""")}
    }
    @Test fun promptsDiscloseEnforcementAndNeverClaimAutomaticCompletion() {
        val draft=ChatPlan(listOf(PlanStep("Inspect")))
        assertTrue(draft.prompt().contains("not a native read-only sandbox"))
        assertTrue(draft.approve().prompt().contains("not execution evidence"))
        assertEquals("",ChatPlan().prompt())
    }
    @Test fun storeSeparatesProjectsAndChatsAndPersistsApproval() {
        val context=RuntimeEnvironment.getApplication()
        val store=ChatPlanStore(context)
        val plan=ChatPlan(listOf(PlanStep("Unique step"))).approve()
        store.save("ab","c",plan)
        assertEquals(plan,ChatPlanStore(context).load("ab","c"))
        assertEquals(ChatPlan(),store.load("a","bc"))
        assertEquals(ChatPlan(),store.load("ab","d"))
        store.save("ab","c",ChatPlan())
        assertEquals("",store.load("ab","c").prompt())
    }
}
