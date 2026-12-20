package com.puzzlequest.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.puzzlequest.ui.screens.ClueJournalScreen
import com.puzzlequest.ui.screens.HomeScreen
import com.puzzlequest.ui.screens.ResultsHistoryScreen
import com.puzzlequest.ui.screens.ScannerScreen
import com.puzzlequest.ui.screens.TaskDetailScreen
import com.puzzlequest.ui.screens.TaskListScreen
import com.puzzlequest.ui.state.FeedbackBanner
import com.puzzlequest.ui.state.FeedbackType
import com.puzzlequest.ui.viewmodel.GameViewModel

private sealed class AppRoute(val route: String, val title: String, val icon: ImageVector) {
    data object Home : AppRoute("home", "Ana Sayfa", Icons.Default.Home)
    data object Tasks : AppRoute("tasks", "Görevler", Icons.AutoMirrored.Filled.List)
    data object Scanner : AppRoute("scanner", "QR Tara", Icons.Default.QrCodeScanner)
    data object Journal : AppRoute("journal", "Günlük", Icons.AutoMirrored.Filled.MenuBook)
    data object Results : AppRoute("results", "Geçmiş", Icons.Default.History)

    companion object {
        const val TASK_DETAIL_PATTERN = "task/{taskId}"
        fun taskDetail(taskId: String) = "task/$taskId"
    }
}

private val bottomTabs = listOf(
    AppRoute.Home,
    AppRoute.Tasks,
    AppRoute.Scanner,
    AppRoute.Journal,
    AppRoute.Results
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PuzzleQuestApp(viewModel: GameViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTaskDetail = currentRoute?.startsWith("task/") == true

    // Navigate directly to a task when its station code is successfully activated.
    LaunchedEffect(uiState.lastActivatedTaskId) {
        val taskId = uiState.lastActivatedTaskId ?: return@LaunchedEffect
        viewModel.consumeLastActivatedTask()
        navController.navigate(AppRoute.taskDetail(taskId)) {
            launchSingleTop = true
        }
    }

    val topBarTitle = when {
        isTaskDetail -> "Görev Ayrıntısı"
        currentRoute == AppRoute.Tasks.route -> "Görev Listesi"
        currentRoute == AppRoute.Scanner.route -> "QR Tara & Kod Gir"
        currentRoute == AppRoute.Journal.route -> "İpucu Günlüğü"
        currentRoute == AppRoute.Results.route -> "Sonuçlar ve Geçmiş"
        else -> "PuzzleQuest"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = topBarTitle,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    if (isTaskDetail) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Geri"
                            )
                        }
                    }
                },
                actions = {
                    val active = uiState.activeSession
                    val maxScore = uiState.scenario?.maxScore() ?: 500
                    if (active != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text(
                                text = "${active.totalScore}/$maxScore",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar {
                bottomTabs.forEach { tab ->
                    val selected = currentRoute == tab.route ||
                        (isTaskDetail && tab == AppRoute.Tasks)
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.title) },
                        label = { Text(tab.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            uiState.feedback?.let { banner ->
                FeedbackBannerCard(
                    banner = banner,
                    onDismiss = { viewModel.dismissFeedback() }
                )
            }

            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Oyun verileri yükleniyor...")
                        }
                    }
                }

                uiState.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Bir hata oluştu",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = uiState.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = { viewModel.refresh() }) {
                                Text("Tekrar Dene")
                            }
                        }
                    }
                }

                else -> {
                    NavHost(
                        navController = navController,
                        startDestination = AppRoute.Home.route,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(AppRoute.Home.route) {
                            HomeScreen(
                                uiState = uiState,
                                onStartNewGame = { playerName ->
                                    viewModel.startNewGame(playerName)
                                    navController.navigate(AppRoute.Tasks.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = false
                                        }
                                        launchSingleTop = true
                                    }
                                },
                                onResumeGame = {
                                    if (viewModel.resumeActiveGame()) {
                                        navController.navigate(AppRoute.Tasks.route) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onOpenHistory = {
                                    navController.navigate(AppRoute.Results.route) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }

                        composable(AppRoute.Tasks.route) {
                            TaskListScreen(
                                uiState = uiState,
                                onTaskClick = { taskId ->
                                    navController.navigate(AppRoute.taskDetail(taskId))
                                },
                                onStartNewGame = {
                                    viewModel.startNewGame()
                                },
                                onOpenScanner = {
                                    navController.navigate(AppRoute.Scanner.route) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }

                        composable(AppRoute.Scanner.route) {
                            ScannerScreen(
                                uiState = uiState,
                                onCodeSourceScanned = { source ->
                                    viewModel.activateStation(source)
                                },
                                onManualCodeSubmitted = { rawCode ->
                                    viewModel.activateManualCode(rawCode)
                                },
                                onStartNewGame = {
                                    viewModel.startNewGame()
                                }
                            )
                        }

                        composable(AppRoute.Journal.route) {
                            ClueJournalScreen(uiState = uiState)
                        }

                        composable(AppRoute.Results.route) {
                            ResultsHistoryScreen(uiState = uiState)
                        }

                        composable(
                            route = AppRoute.TASK_DETAIL_PATTERN,
                            arguments = listOf(navArgument("taskId") { type = NavType.StringType })
                        ) { entry ->
                            val taskId = entry.arguments?.getString("taskId").orEmpty()
                            TaskDetailScreen(
                                taskId = taskId,
                                uiState = uiState,
                                onSubmitAnswer = { id, input ->
                                    viewModel.submitAnswer(id, input)
                                },
                                onRequestHint = { id, hintIndex ->
                                    viewModel.requestHint(id, hintIndex)
                                },
                                onOpenScanner = {
                                    navController.navigate(AppRoute.Scanner.route) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackBannerCard(
    banner: FeedbackBanner,
    onDismiss: () -> Unit
) {
    val (bg, fg) = when (banner.type) {
        FeedbackType.SUCCESS -> MaterialTheme.colorScheme.secondaryContainer to
            MaterialTheme.colorScheme.onSecondaryContainer

        FeedbackType.ERROR -> MaterialTheme.colorScheme.errorContainer to
            MaterialTheme.colorScheme.onErrorContainer

        FeedbackType.WARNING -> MaterialTheme.colorScheme.tertiaryContainer to
            MaterialTheme.colorScheme.onTertiaryContainer

        FeedbackType.INFO -> MaterialTheme.colorScheme.primaryContainer to
            MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = bg,
            contentColor = fg
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = banner.message,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Bildirimi kapat"
                )
            }
        }
    }
}
