//
//  CartLineItem.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import Foundation

// Catalog edits must not rewrite the item details or prices recorded on an order.
struct CartLineItem: Codable, Hashable, Equatable, Sendable {
    let saleItemId: String
    let name: String
    let price: Price
    var qty: Int
    let createdAt: Date
    let image: PhotoReference?

    private enum CodingKeys: String, CodingKey {
        case saleItemId, name, price, qty, createdAt, image
    }

    init(
        saleItemId: String,
        name: String,
        price: Price,
        qty: Int = 1,
        createdAt: Date = Date(),
        image: PhotoReference? = nil
    ) {
        self.saleItemId = saleItemId
        self.name = name
        self.price = price
        self.qty = qty
        self.createdAt = createdAt
        self.image = image
    }

    init(from saleItem: SaleItem, qty: Int = 1) {
        self.init(
            saleItemId: saleItem.documentId.id,
            name: saleItem.name,
            price: saleItem.price,
            qty: qty,
            image: saleItem.image
        )
    }

    static func newLineItemId() -> String { UUID().uuidString }
}
