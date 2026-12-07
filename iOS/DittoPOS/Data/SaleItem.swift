//
//  SaleItem.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import Foundation

struct SaleItem: Decodable, Hashable, Sendable {
    let documentId: DocumentID
    let name: String
    let price: Price
    let quantity: Int64
    let image: PhotoReference?

    private enum CodingKeys: String, CodingKey {
        case documentId = "_id"
        case name, price, quantity, image
    }

    init(documentId: DocumentID, name: String, price: Price, quantity: Int64, image: PhotoReference? = nil) {
        self.documentId = documentId
        self.name = name
        self.price = price
        self.quantity = quantity
        self.image = image
    }

    var metadata: SaleItemMetadata {
        SaleItemMetadata(documentId: documentId, name: name, price: price)
    }

    static let collectionName = "sale_items_v2"
}

struct SaleItemMetadata: Hashable, Sendable {
    let documentId: DocumentID
    let name: String
    let price: Price

}

struct SaleItemCreation: Sendable {
    let metadata: SaleItemMetadata
    let initialQuantity: Int64

}

extension SaleItem: CustomStringConvertible {
    var description: String { "\(name): \(price.description)" }
}

struct SaleItemEdit: Sendable {
    let metadata: SaleItemMetadata
    var quantity: Int64? = nil
    var photo: PhotoEdit = .keep
}
