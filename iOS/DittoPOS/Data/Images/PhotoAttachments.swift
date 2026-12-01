import DittoSwift
import Foundation

enum PhotoAttachments {
    static func importPhoto(_ data: Data, mimeType: String, store: DittoStore) async throws -> DittoAttachment {
        try await store.newAttachment(data: data, metadata: ["mime_type": mimeType])
    }

    static func reference(to attachment: DittoAttachment) -> PhotoReference {
        PhotoReference(id: attachment.id, len: attachment.len, metadata: attachment.metadata)
    }

    // https://docs.ditto.live/sdk/latest/crud/working-with-attachments
    static func replace(_ attachment: DittoAttachment, for id: DocumentID, executor: any DittoQueryExecuting & Sendable) async throws {
        try await executor.execute(
            query: """
                UPDATE COLLECTION sale_items (image ATTACHMENT) SET image = :image
                WHERE _id.id = :id AND _id.locationId = :locationId
                """,
            arguments: ["image": attachment, "id": id.id, "locationId": id.locationId]
        )
    }

    static func remove(for id: DocumentID, executor: any DittoQueryExecuting & Sendable) async throws {
        try await executor.execute(
            query: """
                UPDATE COLLECTION sale_items (image ATTACHMENT) UNSET image
                WHERE _id.id = :id AND _id.locationId = :locationId
                """,
            arguments: ["id": id.id, "locationId": id.locationId]
        )
    }

    static func copy(_ reference: PhotoReference, to orderId: DocumentID, lineItemId: String, executor: any DittoQueryExecuting & Sendable) async throws {
        let line = dqlIdentifier(lineItemId)
        // Even with strict mode off, DQL needs parent MAPs to declare a nested ATTACHMENT.
        // https://docs.ditto.live/dql/types-and-definitions
        try await executor.execute(
            query: """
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
                """,
            arguments: ["image": reference.token, "id": orderId.id, "locationId": orderId.locationId]
        )
    }
}
