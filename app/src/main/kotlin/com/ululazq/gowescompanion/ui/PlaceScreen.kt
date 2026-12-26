package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.domain.FoundPlace
import com.ululazq.gowescompanion.domain.Place
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONException

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data object Failed : SearchState
    data class Done(val query: String, val places: List<FoundPlace>) : SearchState
}

class PlaceViewModel(private val container: AppContainer) : ViewModel() {
    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search = _search.asStateFlow()
    val current = container.settings.settings.map { it.place }.loadableIn(this)
    private var running: Job? = null

    fun search(query: String) {
        running?.cancel()
        _search.value = SearchState.Loading
        running = viewModelScope.launch {
            _search.value = try {
                SearchState.Done(query.trim(), container.openMeteo.search(query))
            } catch (_: IOException) {
                SearchState.Failed
            } catch (_: JSONException) {
                SearchState.Failed
            }
        }
    }

    /** Berjalan di luar layar ini, supaya pengambilan datanya tidak batal saat layar langsung ditutup. */
    fun choose(place: Place) {
        container.receiverScope.launch { container.autoConditions.setPlace(place) }
    }
}

@Composable
fun PlaceScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { PlaceViewModel(it) }
    val current by viewModel.current.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val canSearch = query.trim().length >= 2
    val submit = {
        if (canSearch) {
            focus.clearFocus()
            viewModel.search(query)
        }
    }
    AppScaffold("Lokasi", onBack = onBack) { padding ->
        LoadableContent(current, padding) { place ->
            ScreenColumn(padding) {
                Text("Sekarang: ${place.name}", style = MaterialTheme.typography.titleMedium)
                BodyText("Dipakai untuk AQI, cuaca, dan jam sholat. Nama kecamatan juga bisa dicari. App tidak membaca GPS.")
                KontrolNetral {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Nama kota") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium,
                        shape = MaterialTheme.shapes.small,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                    )
                }
                PrimaryButton("Cari lokasi", submit, enabled = canSearch && search != SearchState.Loading)
                SearchResult(search) { found ->
                    viewModel.choose(found.place)
                    onBack()
                }
            }
        }
    }
}

@Composable
private fun SearchResult(search: SearchState, onChoose: (FoundPlace) -> Unit) {
    when (search) {
        SearchState.Idle -> Unit
        SearchState.Loading -> BodyText("Mencari lokasi...")
        SearchState.Failed -> BodyText("Tidak bisa mencari. Cek internet, lalu tekan Cari lokasi lagi.")
        is SearchState.Done ->
            if (search.places.isEmpty()) {
                BodyText("\"${search.query}\" tidak ketemu. Coba nama kota atau kecamatan terdekat.")
            } else {
                GroupCard {
                    search.places.forEachIndexed { i, found ->
                        if (i > 0) RowDivider()
                        LinkRow(found.place.name, found.region.ifEmpty { "Indonesia" }, { onChoose(found) })
                    }
                }
            }
    }
}
