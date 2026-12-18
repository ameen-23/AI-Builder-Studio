package com.ameen.aibuilderstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ameen.aibuilderstudio.ui.*

@Composable
fun HomeScreen(go: (String) -> Unit) {
    val uri = LocalUriHandler.current
    Page("AI Builder Studio", null) {
        Text("Powered by Ameen", color = Purple, fontWeight = FontWeight.SemiBold)
        val builders = listOf(
            Triple("website", "🌐  Website Builder", "Generate, preview and deploy websites"),
            Triple("android", "📱  Android App Builder", "Generate apps and build APK or AAB"),
            Triple("files", "📄  File Maker", "PDF, Word, Excel, PowerPoint, code and more"),
            Triple("mod", "🛠  MOD Studio", "Inspect and edit APKs and ZIPs you own"),
        )
        builders.forEachIndexed { i, (route, title, sub) ->
            OutlinedCard(
                onClick = { go(route) }, modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, if (i % 2 == 0) Green else Purple),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text("Manage", style = MaterialTheme.typography.titleSmall)
        listOf(
            "projects" to "My Projects", "hosting" to "Hosting Dashboard", "builds" to "Build History",
            "deployments" to "Deployment History", "settings" to "Settings", "help" to "Help",
        ).forEach { (route, label) ->
            Card(onClick = { go(route) }, modifier = Modifier.fillMaxWidth()) { Text(label, Modifier.padding(16.dp)) }
        }
        Text("Explore More Apps", style = MaterialTheme.typography.titleSmall)
        Button(
            onClick = { uri.openUri("https://primeapk-store.primeapkstore.workers.dev/") },
            colors = ButtonDefaults.buttonColors(containerColor = Purple, contentColor = androidx.compose.ui.graphics.Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Open PrimeAPK Store") }
    }
}
