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

    static func apply(_ change: CartChange, store: DittoStore) async throws {
        let id = change.orderId
        var assignments: [String] = []
        var arguments: [String: any Sendable] = ["id": id.id, "locationId": id.locationId]
        for (index, entry) in change.updatedLines.enumerated() {
            let parameter = "line\(index)"
            assignments.append("cart.\(quoteDQLIdentifier(entry.key)) = deserialize_json(:\(parameter))")
            arguments[parameter] = try entry.value.dittoJSONString()
        }
        if let status = change.status {
            let entry = StatusLogDerivation.entry(status)
            assignments.append("status_log.\(quoteDQLIdentifier(entry.timestamp)) = :status")
            arguments["status"] = entry.status
        }
        let removedPaths = change.removedLines.map { "cart.\(quoteDQLIdentifier($0))" }.joined(separator: ", ")
        guard !assignments.isEmpty || !removedPaths.isEmpty else { return }
        let setClause = assignments.isEmpty ? "" : "SET \(assignments.joined(separator: ",\n    "))"
        let unsetClause = removedPaths.isEmpty ? "" : "UNSET \(removedPaths)"
        let orderQuery = """
            UPDATE \(photoCollection(change.updatedLines))
            \(setClause)
            \(unsetClause)
            WHERE _id.id = :id AND _id.locationId = :locationId
            """
        let orderArguments = arguments
        let stockDeltas = change.stockDeltas.filter { $0.value != 0 }
        guard !stockDeltas.isEmpty else {
            try await store.execute(query: orderQuery, arguments: orderArguments)
            return
        }
        // Stock and cart edits must become visible together on this device.
        // https://docs.ditto.live/sdk/latest/crud/transactions
        try await store.transaction { transaction in
            try await transaction.execute(query: orderQuery, arguments: orderArguments)
            for (itemId, delta) in stockDeltas {
                try await transaction.execute(
                    query: """
                        UPDATE \(SaleItem.collectionName)
                        APPLY quantity INCREMENT BY :delta
                        WHERE _id.id = :id AND _id.locationId = :locationId
                        """,
                    arguments: ["delta": delta, "id": itemId.id, "locationId": itemId.locationId])
            }
            return .commit
        }
    }

    static func addPayment(
        _ payment: Payment, paymentId: String, to id: DocumentID, executor: any DittoQueryExecuting & Sendable
    ) async throws {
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

    static func updateStatus(
        _ status: OrderStatus, of id: DocumentID, at date: Date = Date(), executor: any DittoQueryExecuting & Sendable
    ) async throws {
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
}
