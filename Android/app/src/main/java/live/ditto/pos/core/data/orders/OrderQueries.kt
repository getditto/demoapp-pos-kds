package live.ditto.pos.core.data.orders

import live.ditto.pos.core.data.quoteDqlIdentifier

internal fun Order.cartPathsForUnset(): String = cart.keys.joinToString(", ") { "cart.${quoteDqlIdentifier(it)}" }
