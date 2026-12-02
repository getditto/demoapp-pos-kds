import DittoSwift
import Foundation

enum CartCommands {
    struct Statement: Sendable {
        let query: String
        let arguments: [String: any Sendable]
    }

    static func apply(_ change: CartChange, store: DittoStore) async throws {
        let statements = try statements(for: change)
        // Stock and cart edits must become visible together on this device.
        // https://docs.ditto.live/sdk/latest/crud/transactions
        try await store.transaction { transaction in
            for statement in statements {
                try await transaction.execute(query: statement.query, arguments: statement.arguments)
            }
            return .commit
        }
    }

    static func statements(for change: CartChange) throws -> [Statement] {
        let id = change.orderId
        let identity: [String: any Sendable] = ["id": id.id, "locationId": id.locationId]
        var result: [Statement] = []
        for (key, line) in change.updatedLines.sorted(by: { $0.key < $1.key }) {
            let path = quoteDQLIdentifier(key)
            result.append(Statement(query: """
                UPDATE \(Order.collectionName)
                SET cart.\(path) = deserialize_json(:line)
                WHERE _id.id = :id AND _id.locationId = :locationId
                """, arguments: identity.merging(["line": try line.dittoJSONString()]) { _, new in new }))
            if let image = line.image {
                // Parent MAPs are required to type the nested ATTACHMENT leaf.
                // https://docs.ditto.live/dql/types-and-definitions
                result.append(Statement(query: """
                    UPDATE COLLECTION \(Order.collectionName) (
                        cart MAP(
                            \(path) MAP(
                                image ATTACHMENT
                            )
                        )
                    )
                    SET cart.\(path).image = :image
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """, arguments: identity.merging(["image": image.token]) { _, new in new }))
            }
        }
        if !change.removedLines.isEmpty {
            let paths = change.removedLines.sorted().map { "cart.\(quoteDQLIdentifier($0))" }.joined(separator: ", ")
            result.append(Statement(query: """
                UPDATE \(Order.collectionName) UNSET \(paths)
                WHERE _id.id = :id AND _id.locationId = :locationId
                """, arguments: identity))
        }
        for (itemId, delta) in change.stockDeltas.sorted(by: { $0.key.id < $1.key.id }) where delta != 0 {
            result.append(Statement(query: """
                UPDATE \(SaleItem.collectionName) APPLY quantity INCREMENT BY :delta
                WHERE _id.id = :id AND _id.locationId = :locationId
                """, arguments: ["id": itemId.id, "locationId": itemId.locationId, "delta": delta]))
        }
        if let status = change.status {
            let entry = StatusLogDerivation.entry(status)
            result.append(Statement(query: """
                UPDATE \(Order.collectionName)
                SET status_log.\(quoteDQLIdentifier(entry.timestamp)) = :status
                WHERE _id.id = :id AND _id.locationId = :locationId
                """, arguments: identity.merging(["status": entry.status]) { _, new in new }))
        }
        return result
    }
}
