package com.ameen.aibuilderstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ameen.aibuilderstudio.ui.*

private val Navy = Color(0xFF090D1A)
private val Cyan = Color(0xFF58E7E8)
private val Gold = Color(0xFFE9D49B)
private val Pink = Color(0xFFE9A7F5)

@Composable
fun HomeScreen(go: (String) -> Unit) {
    val uri = LocalUriHandler.current
    Page("⚛  AI Builder Studio", null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Powered by ", color = Color(0xFFB58AFB), fontWeight = FontWeight.Bold)
            Text("Ameen", color = Gold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(Gold, Color.Transparent))))
            Text(" ✦", color = Gold)
        }
        val cards = listOf(
            Triple("website", "🌐", "Website Builder") to "Generate, preview and deploy websites",
            Triple("android", "▣", "Android App Builder") to "Generate apps and build APK or AAB",
            Triple("files", "▤", "File Maker") to "PDF, Word, Excel, PowerPoint and code",
            Triple("mod", "⚒", "MOD Studio") to "Inspect and edit APKs and ZIPs you own",
        )
        cards.chunked(2).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { col, item ->
                    val (route, icon, title) = item.first
                    val tint = if ((rowIndex + col) % 2 == 0) Cyan else Color(0xFFB28CFF)
                    Card(
                        onClick = { go(route) },
                        modifier = Modifier.weight(1f).height(190.dp).shadow(9.dp, RoundedCornerShape(22.dp)),
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.5.dp, tint.copy(alpha = .85f)),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF151B2B)),
                    ) {
                        Column(
                            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha=.12f), Color(0xFF171A2A)))).padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(icon, color = tint, style = MaterialTheme.typography.displaySmall)
                            Spacer(Modifier.height(9.dp))
                            Text(title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(5.dp))
                            Text(item.second, color = Color(0xFFBFC5D6), style = MaterialTheme.typography.bodySmall, maxLines = 3)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Manage", color = Color(0xFFD6D9E5), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).height(1.dp).background(Gold.copy(alpha=.55f)))
        }
        listOf(
            Triple("projects", "▱", "My Projects"),
            Triple("hosting", "☁", "Hosting Dashboard"),
            Triple("builds", "◷", "Build History"),
            Triple("deployments", "🚀", "Deployment History"),
            Triple("apis", "✧", "API Manager"),
            Triple("settings", "⚙", "Settings"),
        ).forEach { (route, icon, label) ->
            Card(
                onClick = { go(route) }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(17.dp),
                border = BorderStroke(1.dp, Color(0xFF3D465B)),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF171D2B)),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal=17.dp, vertical=17.dp), verticalAlignment=Alignment.CenterVertically) {
                    Text(icon, color=Gold, style=MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(14.dp))
                    Text(label, color=Color.White, style=MaterialTheme.typography.titleMedium, modifier=Modifier.weight(1f))
                    Text("›", color=Color(0xFF929BB0), style=MaterialTheme.typography.headlineSmall)
                }
            }
        }
        Text("Explore More Apps", color=Gold, fontWeight=FontWeight.SemiBold)
        Button(
            onClick = { uri.openUri("https://primeapk.primeapkstore.workers.dev/") },
            colors = ButtonDefaults.buttonColors(containerColor = Purple, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Open PrimeAPK Store") }
    }
}
