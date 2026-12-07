package com.ultimatedevstudio.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ultimatedevstudio.app.ui.ai.AiAssistantScreen
import com.ultimatedevstudio.app.ui.builder.BuildConsoleScreen
import com.ultimatedevstudio.app.ui.dashboard.DashboardScreen
import com.ultimatedevstudio.app.ui.designer.VisualDesignerScreen
import com.ultimatedevstudio.app.ui.editor.EditorScreen
import com.ultimatedevstudio.app.ui.git.GitHubScreen
import com.ultimatedevstudio.app.ui.settings.SettingsScreen
import com.ultimatedevstudio.app.ui.updater.AppUpdateScreen

@Composable
fun StudioNavHost() {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = "dashboard") {
        composable("dashboard") {
            DashboardScreen(
                onOpenProject = { projectId -> navController.navigate("editor/$projectId") },
                onOpenUpcomingModule = { route ->
                    when {
                        route.contains("GitHub", ignoreCase = true) -> navController.navigate("github")
                        route.contains("Settings", ignoreCase = true) -> navController.navigate("settings")
                        else -> navController.navigate("github")
                    }
                }
            )
        }

        composable("github") {
            GitHubScreen(
                onBack = { navController.popBackStack() },
                onProjectImported = { projectId ->
                    navController.popBackStack()
                    navController.navigate("editor/$projectId")
                }
            )
        }

        composable("settings") {
            SettingsScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "editor/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId").orEmpty()
            EditorScreen(
                onBackToDashboard = { navController.popBackStack() },
                onOpenVisualDesigner = { if (projectId.isNotEmpty()) navController.navigate("designer/$projectId") },
                onOpenBuildCenter = { if (projectId.isNotEmpty()) navController.navigate("builder/$projectId") },
                onOpenAiAssistant = { if (projectId.isNotEmpty()) navController.navigate("ai/$projectId") },
                onOpenUpdateManager = { if (projectId.isNotEmpty()) navController.navigate("updater/$projectId") }
            )
        }

        composable(
            route = "designer/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) {
            VisualDesignerScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "builder/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) {
            BuildConsoleScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "ai/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) {
            AiAssistantScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "updater/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) {
            AppUpdateScreen(onBack = { navController.popBackStack() })
        }
    }
}
