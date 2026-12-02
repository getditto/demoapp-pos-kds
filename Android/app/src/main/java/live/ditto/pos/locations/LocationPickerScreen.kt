package live.ditto.pos.locations

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import live.ditto.pos.core.data.locations.Location
import live.ditto.pos.core.data.repository.OrdersRepository
import live.ditto.pos.core.presentation.composables.DemoLocationsList
import live.ditto.pos.pos.CartSession
import live.ditto.pos.settings.AppSettings
import live.ditto.ui.AppTextButton
import javax.inject.Inject

@HiltViewModel
class LocationPickerViewModel @Inject constructor(settings: AppSettings, orders: OrdersRepository, val session: CartSession) : ViewModel() {
    private var activeLocation: String? = null
    val model = LocationSwitchModel(session, orders::observeOrder, orders::apply, { activeLocation }, viewModelScope)
    init {
        viewModelScope.launch {
            settings.locationIdFlow().collect {
                activeLocation = it
                model.refresh()
            }
        }
        viewModelScope.launch { session.selectedId.collect { model.refresh() } }
    }
}

@Composable
fun LocationPickerScreen(locations: List<Location>, onLocation: (String, () -> Unit) -> Unit, onSelected: (String) -> Unit, viewModel: LocationPickerViewModel = hiltViewModel()) {
    val state by viewModel.model.state.collectAsStateWithLifecycle()
    val busy by viewModel.session.isBusy.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, _ -> viewModel.model.setVisible(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
        lifecycle.addObserver(observer)
        viewModel.model.setVisible(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.model.setVisible(false)
        }
    }
    val activate: (String) -> Unit = { id -> onLocation(id) { onSelected(id) } }
    DemoLocationsList(locations, onDemoLocationSelected = { location ->
        scope.launch { viewModel.model.request(location, activate) }
    }, enabled = !state.isLoading && !busy && !state.didSelect)
    state.destination?.let { destination ->
        AlertDialog(
            onDismissRequest = viewModel.model::dismissConfirmation,
            title = { Text("Switch to ${destination.name}?") },
            text = { Text("Your current cart will be canceled and its items returned to inventory at this location.") },
            dismissButton = { AppTextButton("STAY HERE", viewModel.model::dismissConfirmation) },
            confirmButton = { AppTextButton("SWITCH LOCATION", { scope.launch { viewModel.model.confirm(destination, activate) } }, enabled = !busy && !state.isLoading) }
        )
    }
}
