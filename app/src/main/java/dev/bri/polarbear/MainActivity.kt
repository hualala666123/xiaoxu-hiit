package dev.bri.polarbear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.bri.polarbear.ui.screen.AiCoachScreen
import dev.bri.polarbear.ui.screen.AiFollowSettingsScreen
import dev.bri.polarbear.ui.screen.DebugLogScreen
import dev.bri.polarbear.ui.screen.EcgDetailScreen
import dev.bri.polarbear.ui.screen.EcgListScreen
import dev.bri.polarbear.ui.screen.EcgRecordScreen
import dev.bri.polarbear.ui.screen.FinishScreen
import dev.bri.polarbear.ui.screen.HomeScreen
import dev.bri.polarbear.ui.screen.MoreFeaturesScreen
import dev.bri.polarbear.ui.screen.ScanScreen
import dev.bri.polarbear.ui.screen.SetupScreen
import dev.bri.polarbear.ui.screen.SmartSettingsScreen
import dev.bri.polarbear.ui.screen.TemplateEditorScreen
import dev.bri.polarbear.ui.screen.TemplatesScreen
import dev.bri.polarbear.ui.screen.WorkoutHistoryScreen
import dev.bri.polarbear.ui.screen.WorkoutScreen
import dev.bri.polarbear.ui.screen.WorkoutSessionDetailScreen
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.PolarBearTheme
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.UserSettings
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.WorkoutDraft
import dev.bri.polarbear.workout.WorkoutDraftStore
import dev.bri.polarbear.viewmodel.AiCoachViewModel
import dev.bri.polarbear.viewmodel.BleViewModel
import dev.bri.polarbear.viewmodel.EcgDetailViewModel
import dev.bri.polarbear.viewmodel.EcgListViewModel
import dev.bri.polarbear.viewmodel.EcgRecordViewModel
import dev.bri.polarbear.viewmodel.FinishViewModel
import dev.bri.polarbear.viewmodel.TemplateEditorViewModel
import dev.bri.polarbear.viewmodel.WorkoutExecutionViewModel
import dev.bri.polarbear.viewmodel.WorkoutHistoryViewModel
import dev.bri.polarbear.viewmodel.WorkoutSessionDetailViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        setContent {
            PolarBearTheme {
                val app = application as PolarBearApp
                val settings = app.userSettings
                val startDestination = remember { if (settings.isConfigured) "home" else "setup" }
                val navController = rememberNavController()
                // Activity-scoped so the BLE connection persists across navigation.
                val bleVm: BleViewModel = viewModel()
                var pendingDraft by remember {
                    mutableStateOf(if (app.workoutActive) null else WorkoutDraftStore.load(app))
                }
                var draftError by remember { mutableStateOf<String?>(null) }
                var draftSaving by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                Box(Modifier.fillMaxSize().background(Paper)) {
                    NavHost(navController = navController, startDestination = startDestination) {
                        composable("setup") {
                            SetupScreen(
                                isFirstRun = true,
                                initialAge = UserSettings.DEFAULT_AGE,
                                initialMaxHr = HrMath.tanaka(UserSettings.DEFAULT_AGE),
                                onSave = { age, maxHr ->
                                    settings.save(age, maxHr)
                                    navController.navigate("home") {
                                        popUpTo("setup") { inclusive = true }
                                    }
                                },
                            )
                        }
                        composable("home") {
                            HomeScreen(
                                bleVm = bleVm,
                                onOpenHistory = { navController.navigate("history") },
                                onOpenSettings = { navController.navigate("settings") },
                                onOpenMore = { navController.navigate("more") },
                                onOpenScan = { navController.navigate("scan") },
                                onOpenTemplates = { navController.navigate("templates") },
                                onOpenSmartSettings = { navController.navigate("smart_settings") },
                                onOpenAiFollowSettings = { navController.navigate("ai_follow_settings") },
                                onOpenAiCoach = { navController.navigate("ai_coach?action=home&sessionId=0") },
                                onEditTemplate = { id -> navController.navigate("template_editor/$id") },
                                onStartWorkout = { id -> navController.navigate("workout/$id") },
                            )
                        }
                        composable(
                            route = "ai_coach?action={action}&sessionId={sessionId}&ecgId={ecgId}",
                            arguments = listOf(
                                navArgument("action") {
                                    type = NavType.StringType
                                    defaultValue = "home"
                                },
                                navArgument("sessionId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                },
                                navArgument("ecgId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                },
                            ),
                        ) { backStackEntry ->
                            val action = backStackEntry.arguments?.getString("action") ?: "home"
                            val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                            val ecgId = backStackEntry.arguments?.getLong("ecgId") ?: 0L
                            val aiVm: AiCoachViewModel = viewModel()
                            AiCoachScreen(
                                viewModel = aiVm,
                                action = action,
                                sessionId = sessionId,
                                ecgId = ecgId,
                                onBack = { navController.popBackStack() },
                                onOpenTemplateEditor = { id -> navController.navigate("template_editor/$id") },
                            )
                        }
                        composable("settings") {
                            SetupScreen(
                                isFirstRun = false,
                                initialAge = settings.age,
                                initialMaxHr = settings.maxHr,
                                onSave = { age, maxHr ->
                                    settings.save(age, maxHr)
                                    navController.popBackStack()
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("smart_settings") {
                            SmartSettingsScreen(onBack = { navController.popBackStack() })
                        }
                        composable("ai_follow_settings") {
                            AiFollowSettingsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenAiCoach = { navController.navigate("ai_coach?action=home&sessionId=0") },
                            )
                        }
                        composable("more") {
                            MoreFeaturesScreen(
                                onBack = { navController.popBackStack() },
                                onOpenEcg = { navController.navigate("ecg") },
                                onOpenDebugLog = { navController.navigate("debug_log") },
                            )
                        }
                        composable("debug_log") {
                            DebugLogScreen(onBack = { navController.popBackStack() })
                        }
                        composable("ecg") {
                            val ecgVm: EcgRecordViewModel = viewModel()
                            EcgRecordScreen(
                                viewModel = ecgVm,
                                onBack = { navController.popBackStack() },
                                onOpenList = { navController.navigate("ecg/list") },
                                onOpenScan = { navController.navigate("scan") },
                                onSaved = { id ->
                                    navController.navigate("ecg/detail/$id") {
                                        popUpTo("ecg") { inclusive = true }
                                    }
                                },
                            )
                        }
                        composable("ecg/list") {
                            val listVm: EcgListViewModel = viewModel()
                            EcgListScreen(
                                viewModel = listVm,
                                onBack = { navController.popBackStack() },
                                onNew = { navController.navigate("ecg") },
                                onOpen = { id -> navController.navigate("ecg/detail/$id") },
                            )
                        }
                        composable(
                            route = "ecg/detail/{recordId}",
                            arguments = listOf(
                                navArgument("recordId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                }
                            ),
                        ) { backStackEntry ->
                            val recordId = backStackEntry.arguments?.getLong("recordId") ?: 0L
                            val detailVm: EcgDetailViewModel = viewModel()
                            EcgDetailScreen(
                                viewModel = detailVm,
                                recordId = recordId,
                                onBack = { navController.popBackStack() },
                                onOpenAiCoach = { id ->
                                    navController.navigate("ai_coach?action=ecg&sessionId=0&ecgId=$id")
                                },
                            )
                        }
                        composable("scan") {
                            ScanScreen(
                                viewModel = bleVm,
                                onBack = { navController.popBackStack() },
                                onConnected = { navController.popBackStack() },
                            )
                        }
                        composable("templates") {
                            TemplatesScreen(
                                onBack = { navController.popBackStack() },
                                onEdit = { id -> navController.navigate("template_editor/$id") },
                                onNew = { navController.navigate("template_editor/0") },
                            )
                        }
                        composable(
                            route = "template_editor/{templateId}",
                            arguments = listOf(
                                navArgument("templateId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                }
                            ),
                        ) { backStackEntry ->
                            val templateId = backStackEntry.arguments?.getLong("templateId") ?: 0L
                            val editorVm: TemplateEditorViewModel = viewModel()
                            TemplateEditorScreen(
                                viewModel = editorVm,
                                templateId = templateId,
                                onBack = { navController.popBackStack() },
                                onSaved = { isNew ->
                                    if (isNew) navController.popBackStack("home", false)
                                    else navController.popBackStack()
                                },
                                onDeleted = { navController.popBackStack() },
                            )
                        }
                        composable(
                            route = "workout/{templateId}",
                            arguments = listOf(
                                navArgument("templateId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                }
                            ),
                        ) { backStackEntry ->
                            val templateId = backStackEntry.arguments?.getLong("templateId") ?: 0L
                            val workoutVm: WorkoutExecutionViewModel = viewModel()
                            WorkoutScreen(
                                viewModel = workoutVm,
                                bleVm = bleVm,
                                templateId = templateId,
                                onFinished = { sessionId ->
                                    if (sessionId > 0) {
                                        navController.navigate("finish/$sessionId") {
                                            popUpTo("home")
                                        }
                                    } else {
                                        navController.popBackStack("home", false)
                                    }
                                },
                            )
                        }
                        composable(
                            route = "finish/{sessionId}",
                            arguments = listOf(
                                navArgument("sessionId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                }
                            ),
                        ) { backStackEntry ->
                            val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                            val finishVm: FinishViewModel = viewModel()
                            FinishScreen(
                                viewModel = finishVm,
                                sessionId = sessionId,
                                onViewRecord = { id ->
                                    navController.navigate("history/session/$id") {
                                        popUpTo("home")
                                    }
                                },
                                onAnalyze = { id ->
                                    navController.navigate("ai_coach?action=session&sessionId=$id")
                                },
                                onHome = { navController.popBackStack("home", false) },
                            )
                        }
                        composable("history") {
                            val historyVm: WorkoutHistoryViewModel = viewModel()
                            WorkoutHistoryScreen(
                                viewModel = historyVm,
                                onBack = { navController.popBackStack() },
                                onNavigateToSession = { id ->
                                    navController.navigate("history/session/$id")
                                },
                                onAnalyzeSession = { id ->
                                    navController.navigate("ai_coach?action=session&sessionId=$id")
                                },
                                onOpenAiSummary = {
                                    navController.navigate("ai_coach?action=summary5&sessionId=0")
                                },
                            )
                        }
                        composable(
                            route = "history/session/{sessionId}",
                            arguments = listOf(
                                navArgument("sessionId") {
                                    type = NavType.LongType
                                    defaultValue = 0L
                                }
                            ),
                        ) { backStackEntry ->
                            val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                            val detailVm: WorkoutSessionDetailViewModel = viewModel()
                            WorkoutSessionDetailScreen(
                                viewModel = detailVm,
                                sessionId = sessionId,
                                onBack = { navController.popBackStack() },
                                onAnalyze = { id ->
                                    navController.navigate("ai_coach?action=session&sessionId=$id")
                                },
                            )
                        }
                    }

                    val d = pendingDraft
                    if (d != null) {
                        InterruptedDraftDialog(
                            draft = d,
                            saving = draftSaving,
                            error = draftError,
                            onSave = {
                                if (!draftSaving) {
                                    draftSaving = true
                                    draftError = null
                                    scope.launch {
                                        val result = runCatching { WorkoutDraftStore.saveAsInterrupted(app, d) }
                                        draftSaving = false
                                        val id = result.getOrNull()
                                        if (id != null && id > 0) {
                                            pendingDraft = null
                                            navController.navigate("finish/$id") {
                                                popUpTo("home")
                                            }
                                        } else {
                                            draftError = "保存失败，请重试或放弃"
                                        }
                                    }
                                }
                            },
                            onDiscard = {
                                if (!draftSaving) {
                                    WorkoutDraftStore.clear(app)
                                    pendingDraft = null
                                    draftError = null
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun InterruptedDraftDialog(
    draft: WorkoutDraft,
    saving: Boolean,
    error: String?,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
) {
    val finished = draft.records.count { it.completionStatus != "INTERRUPTED" && it.completionStatus != "SKIPPED" }
    val totalSec = draft.records.sumOf { it.actualDurationSeconds }
    AlertDialog(
        onDismissRequest = {},
        containerColor = Paper,
        title = { Text("发现未完成的训练", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
        text = {
            Text(
                buildString {
                    append("${draft.templateName}\n")
                    append("已完成 $finished 个阶段 · 记录用时 ${formatMinSec(totalSec)}\n")
                    append("只保存了已完成阶段，不含心率曲线。保存后会记为「提前结束 / 中断」，不会自动继续或补做训练。")
                    if (error != null) append("\n$error")
                },
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = if (error != null) ZoneRedDark else Ink2,
            )
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !saving) {
                Text(if (saving) "保存中…" else "保存为中断记录", color = Ink, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDiscard, enabled = !saving) {
                Text("放弃", color = ZoneRedDark)
            }
        },
    )
}
