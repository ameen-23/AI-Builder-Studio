package com.ameen.aibuilderstudio.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ameen.aibuilderstudio.ai.Kind
import com.ameen.aibuilderstudio.ui.screens.*

@Composable
fun StudioRoot(vm: StudioViewModel = viewModel()) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    val open: (Long) -> Unit = { nav.navigate("project/$it") }
    val idArg = listOf(navArgument("id") { type = NavType.LongType })
    NavHost(nav, startDestination = "home") {
        composable("home") { HomeScreen { nav.navigate(it) } }
        composable("website") { WebsiteBuilderScreen(vm, back, open) }
        composable("android") { AppBuilderScreen(vm, back, open) }
        composable("files") { FileMakerScreen(vm, back, open) }
        composable("mod") { ModStudioScreen(vm, back, open) }
        composable("projects") { ProjectsScreen(vm, back, open) }
        composable("project/{id}", idArg) { entry ->
            ProjectScreen(vm, entry.arguments!!.getLong("id"), back) { nav.navigate("preview/$it") }
        }
        composable("preview/{id}", idArg) { entry -> PreviewScreen(vm, entry.arguments!!.getLong("id"), back) }
        composable("hosting") { HostingScreen(vm, back) }
        composable("builds") { BuildHistoryScreen(vm, back) }
        composable("deployments") { DeploymentHistoryScreen(vm, back) }
        composable("settings") { SettingsScreen(vm, back) }
        composable("help") { HelpScreen(back) }
    }
}
