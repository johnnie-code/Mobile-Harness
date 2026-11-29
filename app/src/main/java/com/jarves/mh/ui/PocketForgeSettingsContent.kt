package com.jarves.mh.ui

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarves.mh.pocketforge.PocketForgeScreen

/** Preserve the pf5 Settings entry; all controls now use the native-project worker. */
@Composable
fun PocketForgeSettingsContent() {
    // Settings is a LazyColumn: bound the nested scrollable control panel.
    PocketForgeScreen(Modifier.heightIn(max = 600.dp))
}
