package live.ditto.pos.core.data

/**
 * Quotes one DQL collection or field name, preserving punctuation and embedded backticks.
 *
 * An embedded backtick is doubled so it remains part of the name:
 * ```text
 * line`photo -> `line``photo`
 * ```
 * Quote path segments separately; pass data values as bound parameters.
 * See [identifier rules](https://docs.ditto.live/dql/ids-paths-strings-keywords#rules-for-identifiers)
 * and [parameters](https://docs.ditto.live/dql/ids-paths-strings-keywords#parameters).
 */
internal fun quoteDqlIdentifier(identifier: String): String = "`${identifier.replace("`", "``")}`"
