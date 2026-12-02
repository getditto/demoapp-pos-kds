package live.ditto.pos.core.domain.usecase.ditto

import android.Manifest
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PermissionRequestTest {
    @Test
    fun fineLocationAddsItsRequiredCompanionWithoutDroppingNearbyPermissions() {
        assertArrayEquals(
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            pairedLocationPermissions(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION))
        )
    }

    @Test
    fun completeAndLocationFreeRequestsDoNotGainDuplicateOrExtraPermissions() {
        val paired = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        val nearby = arrayOf(Manifest.permission.BLUETOOTH_SCAN)
        assertArrayEquals(paired, pairedLocationPermissions(paired))
        assertArrayEquals(nearby, pairedLocationPermissions(nearby))
        assertArrayEquals(emptyArray<String>(), pairedLocationPermissions(emptyArray()))
    }
}
