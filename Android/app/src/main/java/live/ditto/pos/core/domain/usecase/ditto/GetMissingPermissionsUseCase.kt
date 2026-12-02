package live.ditto.pos.core.domain.usecase.ditto

import android.Manifest
import live.ditto.ditto_wrapper.DittoManager
import javax.inject.Inject

class GetMissingPermissionsUseCase @Inject constructor(
    private val dittoManager: DittoManager
) {

    operator fun invoke(): Array<String> = pairedLocationPermissions(dittoManager.missingPermissions())
}

// Android 12 can ignore fine-only requests, including upgrades from approximate access.
// https://developer.android.com/develop/sensors-and-location/location/permissions/runtime
internal fun pairedLocationPermissions(missing: Array<String>): Array<String> =
    if (Manifest.permission.ACCESS_FINE_LOCATION in missing && Manifest.permission.ACCESS_COARSE_LOCATION !in missing) {
        missing + Manifest.permission.ACCESS_COARSE_LOCATION
    } else {
        missing
    }
