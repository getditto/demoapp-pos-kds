package live.ditto.pos.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import live.ditto.pos.core.data.repository.SaleItemsRepository
import live.ditto.pos.settings.AppSettings
import javax.inject.Inject

@HiltViewModel
class InventoryViewModel @Inject constructor(settings: AppSettings, val repository: SaleItemsRepository) : ViewModel() {
    val inventory = InventoryModel(viewModelScope, repository::observeLocationSaleItems, repository::increment, repository::restart)
    private var locationId: String? = null
    private val mutableCreation = MutableStateFlow<ItemCreationModel?>(null)
    val creation = mutableCreation.asStateFlow()

    fun beginCreation() {
        val location = locationId ?: return
        inventory.cancelEditing()
        mutableCreation.value = ItemCreationModel(location, { locationId }, repository::create)
    }

    fun finishCreation() {
        mutableCreation.value = null
    }
    init {
        viewModelScope.launch {
            settings.locationIdFlow().collect {
                val selected = it.takeIf(String::isNotEmpty)
                if (locationId != selected) finishCreation()
                locationId = selected
                inventory.setLocation(selected)
            }
        }
    }
}
