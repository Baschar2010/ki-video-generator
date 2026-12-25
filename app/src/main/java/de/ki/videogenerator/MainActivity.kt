package de.ki.videogenerator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.ki.videogenerator.ui.CreateScreen
import de.ki.videogenerator.ui.HomeScreen
import de.ki.videogenerator.ui.KIVideoTheme
import de.ki.videogenerator.ui.LibraryScreen
import de.ki.videogenerator.ui.MainViewModel
import de.ki.videogenerator.ui.ProgressScreen
import de.ki.videogenerator.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KIVideoTheme {
                AppNav()
            }
        }
    }
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as KIVideoApp
    val vm: MainViewModel = viewModel {
        MainViewModel(app)
    }
    val projects by vm.projects.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()

    var currentProjectId by remember { mutableStateOf<String?>(null) }

    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                projects = projects,
                onCreate = { nav.navigate("create") },
                onOpenProject = { id ->
                    currentProjectId = id
                    nav.navigate("progress/$id")
                },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("create") {
            CreateScreen(
                onBack = { nav.popBackStack() },
                onCreated = { id ->
                    currentProjectId = id
                    nav.navigate("progress/$id") {
                        popUpTo("home")
                    }
                },
                onCreateProject = { prompt, dur, aspect, style, quality, lang, chars, narr, mus, sfx, lip, refs ->
                    vm.createProject(prompt, dur, aspect, style, quality, lang, chars, narr, mus, sfx, lip, refs) { id ->
                        currentProjectId = id
                        nav.navigate("progress/$id") { popUpTo("home") }
                    }
                },
            )
        }
        composable(
            "progress/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry ->
            val id = entry.arguments?.getString("id") ?: ""
            // poll the project file for live updates
            var project by remember(id) { mutableStateOf(vm.loadProject(id)) }
            androidx.compose.runtime.LaunchedEffect(id) {
                while (true) {
                    project = vm.loadProject(id)
                    kotlinx.coroutines.delay(1500)
                }
            }
            ProgressScreen(
                project = project,
                onBack = { nav.popBackStack() },
                onCancel = { vm.cancelProject(id); project = vm.loadProject(id) },
                onResume = { vm.resumeProject(id) },
                onOpenResult = { nav.navigate("library") },
            )
        }
        composable("library") {
            LibraryScreen(
                projects = projects,
                onBack = { nav.popBackStack() },
                onDelete = { vm.deleteProject(it) },
                onResume = { vm.resumeProject(it) },
            )
        }
        composable("settings") {
            SettingsScreen(
                providers = providers,
                onBack = { nav.popBackStack() },
                onSave = { vm.saveProvider(it) },
                onDelete = { vm.deleteProvider(it) },
                onTest = { vm.testProvider(it) },
            )
        }
    }
}
