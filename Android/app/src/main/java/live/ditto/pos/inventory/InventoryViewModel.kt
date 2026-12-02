package live.ditto.pos.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.repository.SaleItemsRepository
import live.ditto.pos.settings.AppSettings
import javax.inject.Inject

@HiltViewModel
class InventoryViewModel @Inject constructor(settings: AppSettings, val repository: SaleItemsRepository) : ViewModel() {
    val inventory = InventoryModel(viewModelScope, repository::observeLocationSaleItems, repository::increment, repository::restart)
    private var locationId: String? = null
    private val mutableCreation = MutableStateFlow<ItemCreationModel?>(null)
    val creation = mutableCreation.asStateFlow()
    private val mutableEditing = MutableStateFlow<ItemEditModel?>(null)
    val editing = mutableEditing.asStateFlow()

    fun beginCreation() {
        val location = locationId ?: return
        finishForms()
        inventory.cancelEditing()
        mutableCreation.value = ItemCreationModel(location, { locationId }, repository::create)
    }

    fun beginEditing(item: SaleItem) {
        if (item.documentId.locationId != locationId) return
        finishForms()
        inventory.cancelEditing()
        mutableEditing.value = ItemEditModel(item, { locationId }, repository::edit, repository::delete)
    }

    fun finishForms() {
        mutableCreation.value = null
        mutableEditing.value = null
    }
    init {
        viewModelScope.launch {
            settings.locationIdFlow().collect {
                val selected = it.takeIf(String::isNotEmpty)
                if (locationId != selected) finishForms()
                locationId = selected
                inventory.setLocation(selected)
            }
        }
    }
}
