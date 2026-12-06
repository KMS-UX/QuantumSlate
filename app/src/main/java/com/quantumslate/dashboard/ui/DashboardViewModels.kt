package com.quantumslate.dashboard.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * A ViewModel factory to use instead of Hilt's, or null to use Hilt.
 *
 * Hilt builds ViewModels only for an activity; `hiltViewModel()` throws in the screen saver,
 * which is a service. The screen saver provides its own factory here.
 */
val LocalViewModelFactoryOverride = staticCompositionLocalOf<ViewModelProvider.Factory?> { null }

/** What every dashboard composable calls instead of `hiltViewModel()` directly. */
@Composable
inline fun <reified VM : ViewModel> dashboardViewModel(): VM {
    val override = LocalViewModelFactoryOverride.current
    return if (override != null) viewModel(factory = override) else hiltViewModel()
}
