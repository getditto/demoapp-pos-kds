import DittoSwift
import Foundation

enum OrderCommands {
    static func upsert(_ order: Order, store: DittoStore) async throws {
        let insertQuery = "INSERT INTO pos_orders DOCUMENTS (deserialize_json(:json)) ON ID CONFLICT DO UPDATE_LOCAL_DIFF"
        let insertArguments = ["json": try order.dittoJSONString()]
        let photoUpdates: [(query: String, arguments: [String: any Sendable])] = order.cart.sorted(by: { $0.key < $1.key }).compactMap { lineItemId, item in
            guard let image = item.image else { return nil }
            let line = quoteDQLIdentifier(lineItemId)
            // Even with strict mode off, DQL needs parent MAPs to declare a nested ATTACHMENT.
            // https://docs.ditto.live/dql/types-and-definitions
            let query = """
                UPDATE COLLECTION pos_orders (
                    cart MAP(
                        \(line) MAP(
                            image ATTACHMENT
                        )
                    )
                )
                SET cart.\(line).image = :image
                WHERE _id.id = :id
                    AND _id.locationId = :locationId
                """
            let arguments: [String: any Sendable] = ["image": image.token, "id": order.documentId.id, "locationId": order.documentId.locationId]
            return (query, arguments)
        }
        // The metadata and typed photo references become visible together.
        // https://docs.ditto.live/sdk/latest/crud/transactions
        try await store.transaction { transaction in
            try await transaction.execute(query: insertQuery, arguments: insertArguments)
            for (query, arguments) in photoUpdates {
                try await transaction.execute(query: query, arguments: arguments)
            }
            return .commit
        }
    }

    static func addPayment(_ payment: Payment, paymentId: String, to id: DocumentID, executor: any DittoQueryExecuting & Sendable) async throws {
        try await executor.execute(
            query: "UPDATE pos_orders SET payments.\(quoteDQLIdentifier(paymentId)) = deserialize_json(:payment) WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["payment": try payment.dittoJSONString(), "id": id.id, "locationId": id.locationId]
        )
    }

    static func clearCart(of order: Order, executor: any DittoQueryExecuting & Sendable) async throws {
        guard !order.cart.isEmpty else { return }
        // Map entries need explicit removal; omitting them in an upsert retains them.
        // https://docs.ditto.live/dql/update
        let paths = order.cart.keys.sorted().map { "cart.\(quoteDQLIdentifier($0))" }.joined(separator: ", ")
        try await executor.execute(
            query: "UPDATE pos_orders UNSET \(paths) WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": order.documentId.id, "locationId": order.documentId.locationId]
        )
    }

    static func updateStatus(_ status: OrderStatus, of id: DocumentID, at date: Date = Date(), executor: any DittoQueryExecuting & Sendable) async throws {
        let entry = StatusLogDerivation.entry(status, at: date)
        try await executor.execute(
            query: "UPDATE pos_orders SET status_log.\(quoteDQLIdentifier(entry.timestamp)) = :status WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["status": entry.status, "id": id.id, "locationId": id.locationId]
        )
    }
}
