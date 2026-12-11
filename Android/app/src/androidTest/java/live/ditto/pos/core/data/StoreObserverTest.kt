package live.ditto.pos.core.data

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoreObserverTest {
    @Serializable
    private data class Item(val name: String) {
        @Transient val decodedOnMainThread = Looper.myLooper() == Looper.getMainLooper()
    }

    @Test
    fun adapterBindsLocationAndDecodesOffMainWhileDeliveringToTheUiCollector() = runBlocking {
        // Production uses the SDK's main dispatcher; the other store tests use a worker scope.
        TestDitto.withInstance(dispatcher = Dispatchers.Main.immediate) {
            for ((id, location, name) in listOf(Triple("one", "A", "Other location"), Triple("two", "B", "Initial"))) {
                ditto.store.execute(
                    "INSERT INTO observer_test DOCUMENTS (:item)",
                    mapOf("item" to mapOf("_id" to id, "locationId" to location, "name" to name))
                )
            }
            val results = Channel<List<Item>>(Channel.UNLIMITED)
            val observation = launch(Dispatchers.Main.immediate) {
                ditto.store.observeAsFlow<Item>(
                    "SELECT * FROM observer_test WHERE locationId = :locationId",
                    mapOf("locationId" to "B")
                ).collect { items ->
                    assertTrue("UI delivery must stay on main", Looper.myLooper() == Looper.getMainLooper())
                    items.forEach { assertFalse("Decoding must leave main free", it.decodedOnMainThread) }
                    results.send(items)
                }
            }
            try {
                assertEquals(listOf("Initial"), withTimeout(5_000) { results.receive().map { it.name } })
                ditto.store.execute(
                    "UPDATE observer_test SET name = :name WHERE _id = :id",
                    mapOf("name" to "Updated", "id" to "two")
                )
                assertEquals(listOf("Updated"), withTimeout(5_000) { results.receive().map { it.name } })
            } finally {
                observation.cancelAndJoin()
                results.close()
            }
        }
    }
}
