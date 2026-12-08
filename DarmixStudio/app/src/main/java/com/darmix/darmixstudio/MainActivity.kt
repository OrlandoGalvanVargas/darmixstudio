package com.darmix.darmixstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.darmix.darmixstudio.ui.ProjectsScreen
import com.darmix.darmixstudio.ui.ProjectsViewModel
import com.darmix.darmixstudio.ui.StudioScreen
import com.darmix.darmixstudio.ui.StudioViewModel
import com.darmix.darmixstudio.ui.theme.DarmixStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DarmixStudioApp
        setContent {
            DarmixStudioTheme {
                AppRoot(app)
            }
        }
    }
}

@Composable
private fun AppRoot(app: DarmixStudioApp) {
    var openProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    val projectsViewModel: ProjectsViewModel = viewModel { ProjectsViewModel(app) }
    val current = openProjectId

    if (current == null) {
        ProjectsScreen(projectsViewModel, onOpen = { openProjectId = it })
    } else {
        val owner = remember(current) {
            object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = ViewModelStore()
            }
        }
        DisposableEffect(owner) {
            onDispose { owner.viewModelStore.clear() }
        }
        val studioViewModel: StudioViewModel = viewModel(viewModelStoreOwner = owner, key = current) {
            StudioViewModel(app, current)
        }
        StudioScreen(studioViewModel, onBack = {
            openProjectId = null
            projectsViewModel.refresh()
        })
    }
}
