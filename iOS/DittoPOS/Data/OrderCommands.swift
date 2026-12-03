import DittoSwift
import Foundation

enum OrderCommands {
    static func upsert(_ order: Order, store: DittoStore) async throws {
        try await store.execute(
            query: """
                INSERT INTO \(photoCollection(order.cart))
                DOCUMENTS (deserialize_json(:json))
                ON ID CONFLICT DO UPDATE_LOCAL_DIFF
                """,
            arguments: ["json": try order.dittoJSONString()])
    }

    private static func photoCollection(_ lines: [String: CartLineItem]) -> String {
        let photos = lines.compactMap { lineId, line in
            line.image == nil ? nil : "\(quoteDQLIdentifier(lineId)) MAP(image ATTACHMENT)"
        }
        guard !photos.isEmpty else { return Order.collectionName }
        // Even with strict mode off, DQL needs parent MAPs to declare a nested ATTACHMENT.
        // https://docs.ditto.live/dql/types-and-definitions
        return """
            COLLECTION \(Order.collectionName) (
                cart MAP(
                    \(photos.joined(separator: ",\n        "))
                )
            )
            """
    }

    static func addPayment(_ payment: Payment, paymentId: String, to id: DocumentID, executor: any DittoQueryExecuting & Sendable) async throws {
        try await executor.execute(
            query: """
                UPDATE \(Order.collectionName)
                SET payments.\(quoteDQLIdentifier(paymentId)) = deserialize_json(:payment)
                WHERE _id.id = :id
                    AND _id.locationId = :locationId
                """,
            arguments: ["payment": try payment.dittoJSONString(), "id": id.id, "locationId": id.locationId]
        )
    }

    static func clearCart(of order: Order, executor: any DittoQueryExecuting & Sendable) async throws {
        guard !order.cart.isEmpty else { return }
        // Map entries need explicit removal; omitting them in an upsert retains them.
        // https://docs.ditto.live/dql/update
        let paths = order.cart.keys.sorted().map { "cart.\(quoteDQLIdentifier($0))" }.joined(separator: ", ")
        try await executor.execute(
            query: "UPDATE \(Order.collectionName) UNSET \(paths) WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": order.documentId.id, "locationId": order.documentId.locationId]
        )
    }

    static func updateStatus(_ status: OrderStatus, of id: DocumentID, at date: Date = Date(), executor: any DittoQueryExecuting & Sendable) async throws {
        let entry = StatusLogDerivation.entry(status, at: date)
        try await executor.execute(
            query: """
                UPDATE \(Order.collectionName)
                SET status_log.\(quoteDQLIdentifier(entry.timestamp)) = :status
                WHERE _id.id = :id
                    AND _id.locationId = :locationId
                """,
            arguments: ["status": entry.status, "id": id.id, "locationId": id.locationId]
        )
    }
}
