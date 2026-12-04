package com.jarves.mh.ui

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.context.CompactionRecord
import com.jarves.mh.context.ContextUsage
import com.jarves.mh.context.UsageBand
import com.jarves.mh.context.UsageBasis

/**
 * The context meter.
 *
 * A two pixel rule on the top edge of the composer, filling left to right. It is the whole meter at
 * rest: no badge, no number in the way. The percentage only appears once the chat is past sixty percent,
 * because until then it is not something the user needs to think about. Tapping the rule opens the
 * sheet with the real numbers and the one action that helps.
 */
@Composable
internal fun ContextMeterRule(usage: ContextUsage, onClick: () -> Unit) {
    val accent = when (usage.band) {
        UsageBand.CALM -> MaterialTheme.colorScheme.outlineVariant
        UsageBand.NOTICE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        UsageBand.WARN -> MaterialTheme.colorScheme.primary
        UsageBand.CRITICAL -> MaterialTheme.colorScheme.error
    }
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(usage.percent / 100f)
                        .height(2.dp)
                        .background(accent),
                )
            }
            if (usage.band != UsageBand.CALM) {
                Text(
                    text = usage.percentLabel,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContextSheet(
    usage: ContextUsage,
    compaction: CompactionRecord?,
    messagesCount: Int,
    canCompact: Boolean,
    onCompact: () -> Unit,
    onSetBudget: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = KageSpace.lg)
                .padding(bottom = KageSpace.xl),
            verticalArrangement = Arrangement.spacedBy(KageSpace.sm),
        ) {
            Text("Context", style = MaterialTheme.typography.titleLarge)
            Text(usage.numberLabel, style = MaterialTheme.typography.headlineSmall)
            Text(usage.percentLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(usage.sourceLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(KageSpace.xxs))
            Surface(
                shape = RoundedCornerShape(KageRadius.small),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(KageSpace.sm), verticalArrangement = Arrangement.spacedBy(KageSpace.xxs)) {
                    Text("What compacting keeps", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Your first request and the last six turns, the running plan, your AGENTS.md and USER.md " +
                            "instructions, and the current file changes.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("What it replaces", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Older turns become one note that quotes your own requests. Their full text stays in " +
                            "this chat and expands from the compaction card.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            compaction?.let {
                Text(
                    "Already compacted ${it.summarisedCount} messages · saved ~${it.savedTokens} tokens",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("Compact budget", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(KageSpace.xs)) {
                listOf(60_000, 120_000, 200_000).forEach { preset ->
                    FilterChip(
                        selected = usage.budgetTokens == preset,
                        onClick = { onSetBudget(preset) },
                        label = { Text("${preset / 1000}k") },
                        modifier = Modifier.heightIn(min = 40.dp),
                    )
                }
            }
            Button(
                onClick = onCompact,
                enabled = canCompact,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = KageSize.control),
            ) {
                Text(if (canCompact) "Compact now · $messagesCount messages" else "Nothing old enough to compact yet")
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Close") }
        }
    }
}

/** The card that stands in the transcript where the compacted turns used to be. */
@Composable
internal fun CompactionCard(record: CompactionRecord) {
    var expanded by remember(record.id) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(KageRadius.card),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(KageSpace.sm), verticalArrangement = Arrangement.spacedBy(KageSpace.xxs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Compacted ${record.summarisedCount} messages",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        java.time.Instant.ofEpochMilli(record.atMillis)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Show what was kept")
                }
            }
            if (expanded) {
                Text(record.summary, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "The agent is sent this note instead of those turns. ~${record.savedTokens} tokens freed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
