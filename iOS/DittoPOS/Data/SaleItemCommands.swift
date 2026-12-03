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
        let id = metadata.documentId
        let price: [String: any Sendable] = [
            "amount": metadata.price.amount, "currency": metadata.price.currency.rawValue,
        ]
        var arguments: [String: Any] = [
            "name": metadata.name, "price": price, "id": id.id, "locationId": id.locationId,
        ]
        // Only an intentional quantity edit restarts stock; metadata and photos leave it alone.
        // https://docs.ditto.live/dql/types-and-definitions#counter-settable-counter
        var restart = ""
        if let quantity = edit.quantity {
            restart = "APPLY quantity RESTART WITH :quantity"
            arguments["quantity"] = quantity
        }
        var assignments = "name = :name, price = :price"
        var removal = ""
        switch image {
        case .keep: break
        case .remove: removal = "UNSET image"
        case .replace(let attachment):
            assignments += ", image = :image"
            arguments["image"] = attachment
        }
        try await store.execute(
            query: """
                UPDATE COLLECTION \(SaleItem.collectionName) (image ATTACHMENT)
                \(restart)
                SET \(assignments)
                \(removal)
                WHERE _id.id = :id AND _id.locationId = :locationId
                """,
            arguments: arguments)
    }

    static func delete(_ id: DocumentID, store: DittoStore) async throws {
        try await store.execute(
            query: """
                DELETE FROM \(SaleItem.collectionName)
                WHERE _id.id = :id
                    AND _id.locationId = :locationId
                """,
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
                UPDATE \(SaleItem.collectionName)
                APPLY quantity \(operation) :value
                WHERE _id.id = :id AND _id.locationId = :locationId
                """,
            arguments: ["value": value, "id": id.id, "locationId": id.locationId]
        )
    }

    enum Validation: Error { case negativeQuantity }
}
