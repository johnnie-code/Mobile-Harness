package com.jarves.mh.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.pocketforge.PocketForgeConfig
import com.jarves.mh.pocketforge.PocketForgeService

/**
 * Settings for the PocketForge worker: where the instance lives, the forge token that
 * authorises this device, and one switch that decides whether the phone is available
 * for work. Nothing here runs until the owner turns the switch on.
 */
@Composable
fun PocketForgeSettingsContent() {
    val context = LocalContext.current
    val saved = remember { PocketForgeConfig.load(context) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var token by remember { mutableStateOf(saved.token) }
    var workerName by remember { mutableStateOf(saved.workerName) }
    var enabled by remember { mutableStateOf(PocketForgeConfig.isEnabled(context)) }
    var status by remember { mutableStateOf<String?>(null) }

    Text(
        "Connect this device to a PocketForge instance so an AI working there can run shell, git, build and agent jobs on your phone. The worker polls outward, so no inbound port or tunnel is needed.",
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    OutlinedTextField(
        value = baseUrl,
        onValueChange = { baseUrl = it },
        label = { Text("Service URL") },
        placeholder = { Text("https://your-instance.onrender.com") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = token,
        onValueChange = { token = it },
        label = { Text("Forge token") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = workerName,
        onValueChange = { workerName = it },
        label = { Text("Device name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(onClick = {
            PocketForgeConfig.save(context, baseUrl, token, workerName)
            status = "Saved"
        }) { Text("Save") }

        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(if (enabled) "Worker on" else "Worker off", fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = enabled,
                onCheckedChange = { next ->
                    PocketForgeConfig.save(context, baseUrl, token, workerName)
                    enabled = next
                    if (next) {
                        PocketForgeService.start(context)
                        status = "Starting worker"
                    } else {
                        PocketForgeService.stop(context)
                        status = "Worker stopped"
                    }
                },
            )
        }
    }

    status?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Text(
        "Jobs run inside the same Ubuntu runtime as the coding agents. Keep the app's runtime installed, and leave the notification running while you want the device to accept work.",
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
