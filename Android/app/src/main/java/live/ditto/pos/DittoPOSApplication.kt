package live.ditto.pos

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import live.ditto.ditto_wrapper.DittoManager
import live.ditto.pos.core.data.demo.BundledFoodPhotos
import live.ditto.pos.core.data.demo.DemoSeeder
import live.ditto.pos.core.data.repository.LocationsRepository
import live.ditto.pos.core.data.repository.OrdersRepository
import live.ditto.pos.core.data.repository.SaleItemsRepository
import live.ditto.pos.settings.AppSettings
import javax.inject.Inject

@HiltAndroidApp
class DittoPOSApplication : Application() {

    @Inject lateinit var bundledPhotos: BundledFoodPhotos

    @Inject lateinit var dittoManager: DittoManager

    @Inject lateinit var locationsRepository: LocationsRepository

    @Inject lateinit var ordersRepository: OrdersRepository

    @Inject lateinit var settings: AppSettings

    // Catalog sync must stay active independently of visible tabs.
    @Suppress("unused")
    @Inject
    lateinit var saleItemsRepository: SaleItemsRepository

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dittoInitializationState = MutableStateFlow(false)
    val isDittoInitialized = dittoInitializationState.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            val ditto = dittoManager.requireDitto()
            locationsRepository.startSubscription()
            dittoInitializationState.value = true
            DemoSeeder(ditto, bundledPhotos).seedAll()
            ordersRepository.runEvictionIfDue(selectedCartId = settings.selectedCart())
        }
    }
}
