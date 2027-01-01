package com.blackblast.agent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.blackblast.agent.ui.AboutScreen
import com.blackblast.agent.ui.BlackBlastTheme
import com.blackblast.agent.ui.DashboardScreen
import com.blackblast.agent.ui.DiagnosticsScreen
import com.blackblast.agent.ui.LabScreen
import com.blackblast.agent.ui.LogsScreen
import com.blackblast.agent.ui.PointsManagementScreen
import com.blackblast.agent.ui.MonitoringScreen
import com.blackblast.agent.ui.OnboardingScreen
import com.blackblast.agent.ui.ProfilesScreen
import com.blackblast.agent.ui.ReportsScreen
import com.blackblast.agent.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BlackBlastTheme {
                AppRoot()
            }
        }
    }
}

private data class NavItem(val route: String, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem("dashboard", "داشبورد", Icons.Filled.Home),
    NavItem("lab", "آزمایشگاه", Icons.Filled.Star),
    NavItem("profiles", "پروفایل‌ها", Icons.Filled.Person),
    NavItem("logs", "گزارش‌ها", Icons.Filled.List),
    NavItem("settings", "تنظیمات", Icons.Filled.Settings),
)

@Composable
fun AppRoot() {
    val navController: NavHostController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                navItems.forEach { item ->
                    NavigationBarItem(
                        selected = currentRoute == item.route,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo("dashboard") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "onboarding",
            modifier = Modifier.padding(padding),
        ) {
            composable("onboarding") {
                OnboardingScreen(onDone = {
                    navController.navigate("dashboard") { popUpTo("onboarding") { inclusive = true } }
                })
            }
            composable("dashboard") {
                DashboardScreen(
                    onOpenProfiles = { navController.navigate("profiles") },
                    onOpenSettings = { navController.navigate("settings") },
                    onOpenDiagnostics = { navController.navigate("diagnostics") },
                    onOpenMonitoring = { navController.navigate("monitoring") },
                    onOpenLab = { navController.navigate("lab") },
                    onOpenPoints = { navController.navigate("points") },
                    onOpenLogs = { navController.navigate("logs") },
                )
            }
            composable("lab") {
                LabScreen(onBack = { navController.popBackStack() })
            }
            composable("logs") {
                LogsScreen(onBack = { navController.popBackStack() })
            }
            composable("points") {
                PointsManagementScreen(onBack = { navController.popBackStack() })
            }
            composable("profiles") {
                ProfilesScreen(onBack = { navController.popBackStack() })
            }
            composable("settings") {
                SettingsScreen(
                    onOpenMonitoring = { navController.navigate("monitoring") },
                    onOpenDiagnostics = { navController.navigate("diagnostics") },
                    onOpenReports = { navController.navigate("reports") },
                    onOpenAbout = { navController.navigate("about") },
                )
            }
            composable("monitoring") {
                MonitoringScreen(onBack = { navController.popBackStack() })
            }
            composable("diagnostics") {
                DiagnosticsScreen(onBack = { navController.popBackStack() })
            }
            composable("reports") {
                ReportsScreen(onBack = { navController.popBackStack() })
            }
            composable("about") {
                AboutScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
