package com.jarves.mh.plans

import android.content.Context
import com.jarves.mh.data.ChatHistoryStore
import org.json.JSONArray
import org.json.JSONObject

data class PlanStep(val text: String, val complete: Boolean = false)
data class ChatPlan(val steps: List<PlanStep> = emptyList(), val approved: Boolean = false) {
    fun edit(next: List<PlanStep>) = copy(steps = next, approved = if(next == steps) approved else false)
    fun approve(): ChatPlan { require(steps.isNotEmpty()); validate(); return copy(approved = true) }
    fun validate() {
        require(steps.size <= 100 && steps.all { it.text.isNotBlank() && it.text.length <= 1000 })
    }
    fun prompt(): String = if(steps.isEmpty()) "" else buildString {
        appendLine("<app_owned_checklist>")
        appendLine(if(approved) "The owner approved this checklist. Work on remaining steps as requested. Completion marks are owner-maintained, not execution evidence." else "This checklist is a DRAFT. Discuss the plan and request owner approval before implementation. This is a planning instruction, not a native read-only sandbox.")
        steps.forEachIndexed { i, step -> appendLine("${i+1}. [${if(step.complete) "x" else " "}] ${step.text}") }
        appendLine("</app_owned_checklist>")
    }
    fun encode(): String { validate(); return JSONObject().put("approved",approved).put("steps",JSONArray().also { rows -> steps.forEach {rows.put(JSONObject().put("text",it.text).put("complete",it.complete))} }).toString() }
    companion object {
        fun decode(text: String): ChatPlan {
            if(text.isEmpty()) return ChatPlan()
            val json=JSONObject(text); val rows=json.getJSONArray("steps")
            require(rows.length()<=100)
            return ChatPlan((0 until rows.length()).map {i -> rows.getJSONObject(i).let {PlanStep(it.getString("text"),it.getBoolean("complete"))}}, json.getBoolean("approved")).also {it.validate();require(!it.approved || it.steps.isNotEmpty())}
        }
        /** Explicit paste/import only: never derive completion from process exit or arbitrary agent prose. */
        fun fromMarkdown(text: String): ChatPlan {
            require(text.length<=110000)
            val rows=text.lineSequence().mapNotNull {line -> Regex("^\\s*[-*] \\[([ xX])] (.+)$").matchEntire(line)?.let {PlanStep(it.groupValues[2].trim(),it.groupValues[1].equals("x",true))}}.toList()
            require(rows.isNotEmpty())
            return ChatPlan(rows).also {it.validate()}
        }
    }
}
class ChatPlanStore(context: Context) {
    private val store=ChatHistoryStore(context)
    fun load(project: String,chat: String): ChatPlan { require(project.isNotBlank() && chat.isNotBlank()); return ChatPlan.decode(store.text("${project.length}:$project$chat","plan-v1")) }
    fun save(project: String,chat: String,plan: ChatPlan) {require(project.isNotBlank() && chat.isNotBlank());store.putConfirmed("${project.length}:$project$chat","plan-v1",plan.encode())}
}
