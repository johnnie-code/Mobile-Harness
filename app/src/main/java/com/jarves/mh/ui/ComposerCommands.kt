package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/** App-owned prompt shortcuts. They never claim to invoke unsupported vendor slash APIs. */
internal data class ComposerCommand(val name: String,val description: String,val instruction: String)
internal object ComposerCommands {
    val all=listOf(
        ComposerCommand("plan","Draft a plan before changing files","Inspect the relevant project context and propose a concrete step-by-step plan. Do not edit files until I approve it."),
        ComposerCommand("review","Review current changes","Review the actual project diff for bugs, regressions and missing validation. Explain findings with file references. Do not modify files."),
        ComposerCommand("test","Run relevant project tests","Inspect the project and run the tests appropriate to the current changes. Report the exact commands, results and any blocker. Do not claim tests you did not run."),
        ComposerCommand("explain","Explain code or behavior","Inspect the relevant code and explain how it works, with concrete file references. Do not change files."),
        ComposerCommand("fix","Investigate and fix a problem","Investigate the problem using the actual project files. Make a focused fix and run appropriate validation. Ask if required details cannot be inferred.")
    )
    fun query(prompt: String): String? = prompt.trimStart().takeIf {it.startsWith('/') && !it.contains('\n')}?.substringAfter('/')?.takeWhile {!it.isWhitespace()}
    fun matches(prompt: String): List<ComposerCommand> = query(prompt)?.let {q->all.filter {it.name.startsWith(q,ignoreCase=true)}}.orEmpty()
    fun expand(command: ComposerCommand,prompt: String): String {
        val suffix=prompt.trimStart().dropWhile {!it.isWhitespace()}.trim()
        return command.instruction + if(suffix.isBlank()) "\n\n" else "\n\n$suffix"
    }
}

@Composable internal fun ComposerCommandPalette(prompt: String,choose: (ComposerCommand)->Unit,dismiss: ()->Unit,edit: (String)->Unit) {
    if(ComposerCommands.query(prompt)==null)return
    KageSheet(onDismiss=dismiss) {
        Text("Prompt shortcuts",style=MaterialTheme.typography.titleLarge)
        OutlinedTextField(prompt,edit,label={Text("Find a shortcut")},modifier=Modifier.fillMaxWidth())
        Text("Choose a draft, edit it, then send. These are app shortcuts; native agent commands stay in their terminal.",style=MaterialTheme.typography.bodySmall)
        Column(Modifier.heightIn(max=LocalConfiguration.current.screenHeightDp.dp/3).verticalScroll(rememberScrollState())) {
            val matches=ComposerCommands.matches(prompt)
            if(matches.isEmpty()) Text("No matching shortcut. Edit the command or close shortcuts to keep your text.",style=MaterialTheme.typography.bodySmall)
            matches.forEach {command->KageListItem("/${command.name}",subtitle=command.description,maxSubtitleLines=Int.MAX_VALUE,onClick={choose(command)})}
        }
        TextButton(onClick=dismiss,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Close shortcuts")}
    }
}
