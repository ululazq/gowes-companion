package com.ululazq.gowescompanion.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.container
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Ready<T>(val data: T) : Loadable<T>
    data object Failed : Loadable<Nothing>
}

fun <T> Flow<T>.loadableIn(viewModel: ViewModel): StateFlow<Loadable<T>> =
    map<T, Loadable<T>> { Loadable.Ready(it) }
        .catch { emit(Loadable.Failed) }
        .stateIn(viewModel.viewModelScope, SharingStarted.WhileSubscribed(5_000), Loadable.Loading)

@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = LocalContext.current.container
    return viewModel(factory = viewModelFactory { initializer { create(container) } })
}
