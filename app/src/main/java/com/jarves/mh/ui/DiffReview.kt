package com.jarves.mh.ui

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import com.jarves.mh.model.*
import java.security.MessageDigest

internal data class ReviewHunk(val lines: List<DiffLine>) {
    val range: String get() {
        val old=lines.mapNotNull {it.oldLine};val new=lines.mapNotNull {it.newLine}
        return "old ${old.firstOrNull() ?: "–"}…${old.lastOrNull() ?: "–"}, new ${new.firstOrNull() ?: "–"}…${new.lastOrNull() ?: "–"}"
    }
    fun quoted(): String=lines.joinToString("\n") {line->"${when(line.type) {DiffLineType.ADDITION->"+";DiffLineType.DELETION->"-";else->" "}}${line.text}"}
}
internal object DiffReview {
    fun hunks(change: ChangeItem): List<ReviewHunk> {
        if(change.binary) return emptyList()
        val groups=mutableListOf<ReviewHunk>();var lines=mutableListOf<DiffLine>()
        fun flush() {if(lines.any {it.type==DiffLineType.ADDITION || it.type==DiffLineType.DELETION}) groups+=ReviewHunk(lines.toList());lines=mutableListOf()}
        change.diffLines.forEach {if(it.type==DiffLineType.INFO) flush() else lines+=it};flush()
        return groups
    }
    fun fingerprint(change: ChangeItem): String = MessageDigest.getInstance("SHA-256").digest(buildString {
        append(change.path.length);append(':');append(change.path);append(':');append(change.binary)
        change.diffLines.forEach {append("\n${it.type}:${it.oldLine}:${it.newLine}:${it.text.length}:${it.text}")}
    }.toByteArray(Charsets.UTF_8)).joinToString("") {"%02x".format(it)}
    fun comment(change: ChangeItem,hunk: ReviewHunk,comment: String): String {
        require(comment.isNotBlank() && comment.length<=4000)
        require(hunk in hunks(change))
        return "Review this file-change snapshot before applying my feedback; the working file may have changed.\nFile: ${change.path}\nSnapshot SHA-256: ${fingerprint(change)}\nLines: ${hunk.range}\n\nDisplayed diff:\n${hunk.quoted()}\n\nMy feedback:\n${comment.trim()}"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun FileDiffCard(change: ChangeItem, insertDraft: (String)->Unit) {
    var expanded by remember(change.path) {mutableStateOf(false)}
    var selected by remember(change) {mutableStateOf<ReviewHunk?>(null)}
    var feedback by remember(change) {mutableStateOf("")}
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(KageSpace.md),verticalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
            Text(change.path,style=MaterialTheme.typography.titleSmall)
            Text("File snapshot · +${change.additions} / −${change.deletions}",style=MaterialTheme.typography.labelMedium)
            TextButton(onClick={expanded=!expanded},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(expanded) "Hide file diff" else "Review file diff")}
            if(expanded) {
                Text("Changes since the current checkpoint, not a separate record of every tool edit. Use Changes for Keep and Undo.",style=MaterialTheme.typography.bodySmall)
                val hunks=remember(change) {DiffReview.hunks(change)}
                if(hunks.isEmpty()) Text(change.diffLines.filter {it.type==DiffLineType.INFO}.joinToString("\n") {it.text}.ifBlank {if(change.binary) "Binary file · text preview unavailable" else "No text hunk available"},style=MaterialTheme.typography.bodySmall)
                hunks.forEachIndexed {index,hunk->
                    Text("Hunk ${index+1} · ${hunk.range}",style=MaterialTheme.typography.labelSmall)
                    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {hunk.lines.forEach {line->
                        val prefix=when(line.type) {DiffLineType.ADDITION->"+";DiffLineType.DELETION->"−";else->" "}
                        val bg=when(line.type) {DiffLineType.ADDITION->MaterialTheme.colorScheme.tertiaryContainer;DiffLineType.DELETION->MaterialTheme.colorScheme.errorContainer;else->MaterialTheme.colorScheme.surface}
                        val fg=when(line.type) {DiffLineType.ADDITION->MaterialTheme.colorScheme.onTertiaryContainer;DiffLineType.DELETION->MaterialTheme.colorScheme.onErrorContainer;else->MaterialTheme.colorScheme.onSurface}
                        Surface(color=bg,contentColor=fg) {Text("${line.oldLine ?: ""}  ${line.newLine ?: ""} $prefix ${line.text}",fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall,softWrap=false,modifier=Modifier.padding(horizontal=KageSpace.xs))}
                    }}
                    OutlinedButton(onClick={selected=hunk;feedback=""},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Comment on hunk ${index+1}")}
                }
            }
        }
    }
    selected?.let {hunk->KageSheet(onDismiss={selected=null}) {
        Text("Comment on this hunk",style=MaterialTheme.typography.titleLarge)
        Text("${change.path} · ${hunk.range}",style=MaterialTheme.typography.bodySmall)
        Text("Adds the displayed snapshot and your feedback to the composer. Review and send it yourself; no edit is applied automatically.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(feedback,{feedback=it.take(4000)},label={Text("Hunk feedback")},modifier=Modifier.fillMaxWidth())
        Button(enabled=feedback.isNotBlank(),onClick={insertDraft(DiffReview.comment(change,hunk,feedback));selected=null},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Add feedback to draft")}
        TextButton(onClick={selected=null},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Cancel comment")}
    }}
}
