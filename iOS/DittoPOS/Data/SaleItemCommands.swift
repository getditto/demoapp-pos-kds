import DittoSwift
import Foundation

enum SaleItemCommands {
    // Stock deltas from different peers must compose.
    // https://docs.ditto.live/dql/types-and-definitions#counter-settable-counter
    static let creationCollection = "COLLECTION \(SaleItem.collectionName) (quantity COUNTER, image ATTACHMENT)"

    static func create(_ payload: SaleItemCreation, store: DittoStore, image: DittoAttachment? = nil) async throws {
        guard payload.initialQuantity >= 0 else { throw Validation.negativeQuantity }
        let metadata = payload.metadata
        var document: [String: Any] = [
            "_id": ["id": metadata.documentId.id, "locationId": metadata.documentId.locationId],
            "name": metadata.name,
            "price": ["amount": metadata.price.amount, "currency": metadata.price.currency.rawValue],
            "quantity": payload.initialQuantity,
        ]
        if let image { document["image"] = image }
        _ = try await store.execute(
            query: "INSERT INTO \(creationCollection) DOCUMENTS (:item)",
            arguments: ["item": document]
        )
    }

    static func updateMetadata(_ metadata: SaleItemMetadata, store: DittoStore) async throws {
        try await edit(SaleItemEdit(metadata: metadata), image: .keep, store: store)
    }

    static func edit(_ edit: SaleItemEdit, image: PhotoAttachments.Change, store: DittoStore) async throws {
        if let quantity = edit.quantity, quantity < 0 { throw Validation.negativeQuantity }
        let metadata = edit.metadata
        let identity: [String: any Sendable] = [
            "id": metadata.documentId.id, "locationId": metadata.documentId.locationId,
        ]
        let price: [String: any Sendable] = [
            "amount": metadata.price.amount, "currency": metadata.price.currency.rawValue,
        ]
        var updates: [(query: String, arguments: [String: any Sendable])] = [
            (
                """
                UPDATE \(SaleItem.collectionName) SET name = :name, price = :price
                WHERE _id.id = :id AND _id.locationId = :locationId
                """, identity.merging(["name": metadata.name, "price": price]) { _, new in new }
            )
        ]
        switch image {
        case .keep: break
        case .remove:
            updates.append(
                (
                    """
                    UPDATE COLLECTION \(SaleItem.collectionName) (image ATTACHMENT) UNSET image
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """, identity
                ))
        case .replace(let attachment):
            updates.append(
                (
                    """
                    UPDATE COLLECTION \(SaleItem.collectionName) (image ATTACHMENT) SET image = :image
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """, identity.merging(["image": attachment]) { _, new in new }
                ))
        }
        if let quantity = edit.quantity {
            updates.append(
                (
                    """
                    UPDATE \(SaleItem.collectionName) APPLY quantity RESTART WITH :quantity
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """, identity.merging(["quantity": quantity]) { _, new in new }
                ))
        }
        let statements = updates
        if statements.count == 1 {
            try await store.execute(query: statements[0].query, arguments: statements[0].arguments)
        } else {
            // Only an intentional quantity edit restarts stock; metadata and photos leave it alone.
            // https://docs.ditto.live/dql/types-and-definitions#counter-settable-counter
            try await store.transaction { transaction in
                for statement in statements {
                    try await transaction.execute(query: statement.query, arguments: statement.arguments)
                }
                return .commit
            }
        }
    }

    static func delete(_ id: DocumentID, store: DittoStore) async throws {
        try await store.execute(
            query: "DELETE FROM \(SaleItem.collectionName) WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": id.id, "locationId": id.locationId])
    }

    static func increment(_ delta: Int64, id: DocumentID, store: DittoStore) async throws {
        try await counter("INCREMENT BY", value: delta, id: id, store: store)
    }

    static func restart(_ quantity: Int64, id: DocumentID, store: DittoStore) async throws {
        guard quantity >= 0 else { throw Validation.negativeQuantity }
        try await counter("RESTART WITH", value: quantity, id: id, store: store)
    }

    private static func counter(_ operation: String, value: Int64, id: DocumentID, store: DittoStore) async throws {
        _ = try await store.execute(
            query: """
                UPDATE \(SaleItem.collectionName) APPLY quantity \(operation) :value
                WHERE _id.id = :id AND _id.locationId = :locationId
                """,
            arguments: ["value": value, "id": id.id, "locationId": id.locationId]
        )
    }

    enum Validation: Error { case negativeQuantity }
}
