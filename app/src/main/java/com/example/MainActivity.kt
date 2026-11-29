package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.KbSearchApp
import com.example.viewmodel.AppContainer
import com.example.viewmodel.LibraryViewModel
import com.example.viewmodel.ReviewViewModel
import com.example.viewmodel.SearchViewModel
import com.example.viewmodel.SettingsViewModel

class MainActivity : ComponentActivity() {

    private val appContainer: AppContainer by lazy { AppContainer(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return when (modelClass) {
                        SearchViewModel::class.java -> SearchViewModel(appContainer) as T
                        LibraryViewModel::class.java -> LibraryViewModel(appContainer) as T
                        ReviewViewModel::class.java -> ReviewViewModel(appContainer) as T
                        SettingsViewModel::class.java -> SettingsViewModel(appContainer) as T
                        else -> throw IllegalArgumentException("Unknown ViewModel: $modelClass")
                    }
                }
            }

            val searchVm: SearchViewModel = viewModel(factory = factory)
            val libraryVm: LibraryViewModel = viewModel(factory = factory)
            val reviewVm: ReviewViewModel = viewModel(factory = factory)
            val settingsVm: SettingsViewModel = viewModel(factory = factory)

            KbSearchApp(
                searchVm = searchVm,
                libraryVm = libraryVm,
                reviewVm = reviewVm,
                settingsVm = settingsVm
            )
        }
    }
}
