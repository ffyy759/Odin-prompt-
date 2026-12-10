package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.GeminiAiService
import com.example.data.LocalStore
import com.example.data.PromptRepository
import com.example.model.Prompt
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.update.UpdateManager

sealed class Screen(val route: String, val title: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    object Splash : Screen("splash", "Loading", Icons.Outlined.AutoAwesome, Icons.Filled.AutoAwesome)
    object Home : Screen("home", "Explore", Icons.Outlined.Explore, Icons.Filled.Explore)
    object ImageToPrompt : Screen("image_to_prompt", "AI Vision", Icons.Outlined.AutoFixHigh, Icons.Filled.AutoFixHigh)
    object Saved : Screen("saved", "Saved", Icons.Outlined.BookmarkBorder, Icons.Filled.Bookmark)
    object Admin : Screen("admin", "Admin", Icons.Outlined.AdminPanelSettings, Icons.Filled.AdminPanelSettings)
    object SubscriberGenerate : Screen("subscriber_generate", "Studio", Icons.Outlined.AutoAwesome, Icons.Filled.AutoAwesome)
    object PrivacyPolicy : Screen("privacy_policy", "Privacy", Icons.Outlined.PrivacyTip, Icons.Filled.PrivacyTip)
    object TermsOfService : Screen("terms", "Terms", Icons.Outlined.Description, Icons.Filled.Description)
}

@Composable
fun PromptVaultApp(
    repository: PromptRepository,
    localStore: LocalStore,
    geminiService: GeminiAiService,
    updateManager: UpdateManager
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    var selectedPromptForGen by remember { mutableStateOf<Prompt?>(null) }

    // Exactly 3 tabs: Explore, AI Vision, Saved (VIP tab completely removed)
    val bottomNavItems = listOf(
        Screen.Home,
        Screen.ImageToPrompt,
        Screen.Saved
    )

    val showBottomBar = currentRoute in bottomNavItems.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                Surface(
                    color = VaultSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    border = BorderStroke(1.dp, VaultCardBorder),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                ) {
                    NavigationBar(
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                        modifier = Modifier.height(68.dp)
                    ) {
                        bottomNavItems.forEach { screen ->
                            val isSelected = currentRoute == screen.route
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    navController.navigate(screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) screen.selectedIcon else screen.icon,
                                        contentDescription = screen.title,
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = screen.title,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = VaultPrimary,
                                    selectedTextColor = VaultPrimaryLight,
                                    unselectedIconColor = VaultTextSecondary,
                                    unselectedTextColor = VaultTextMuted,
                                    indicatorColor = VaultSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        },
        containerColor = VaultDarkBackground
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Splash.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Splash.route) {
                SplashScreen(
                    onSplashFinished = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Home.route) {
                HomeScreen(
                    repository = repository,
                    localStore = localStore,
                    updateManager = updateManager,
                    onNavigateToImageToPrompt = { navController.navigate(Screen.ImageToPrompt.route) },
                    onNavigateToSaved = { navController.navigate(Screen.Saved.route) },
                    onNavigateToAdmin = { navController.navigate(Screen.Admin.route) },
                    onNavigateToGenerate = { prompt ->
                        selectedPromptForGen = prompt
                        navController.navigate(Screen.SubscriberGenerate.route)
                    },
                    onNavigateToPolicy = { navController.navigate(Screen.PrivacyPolicy.route) },
                    onNavigateToTerms = { navController.navigate(Screen.TermsOfService.route) }
                )
            }

            composable(Screen.ImageToPrompt.route) {
                ImageToPromptScreen(
                    geminiService = geminiService,
                    localStore = localStore,
                    updateManager = updateManager
                )
            }

            composable(Screen.Saved.route) {
                SavedPromptsScreen(
                    repository = repository,
                    localStore = localStore,
                    onBack = { navController.popBackStack() },
                    onNavigateToGenerate = { prompt ->
                        selectedPromptForGen = prompt
                        navController.navigate(Screen.SubscriberGenerate.route)
                    }
                )
            }

            composable(Screen.Admin.route) {
                AdminScreen(
                    repository = repository,
                    localStore = localStore,
                    onBack = { navController.popBackStack() },
                    onNavigateToPrivacy = { navController.navigate(Screen.PrivacyPolicy.route) },
                    onNavigateToTerms = { navController.navigate(Screen.TermsOfService.route) }
                )
            }

            composable(Screen.SubscriberGenerate.route) {
                SubscriberGenerateScreen(
                    initialPrompt = selectedPromptForGen,
                    geminiService = geminiService,
                    localStore = localStore,
                    updateManager = updateManager,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.PrivacyPolicy.route) {
                PrivacyPolicyScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.TermsOfService.route) {
                TermsOfServiceScreen(
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
