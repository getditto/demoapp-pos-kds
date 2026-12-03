//
//  SaleItemsRepository.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import Combine
import DittoSwift

@MainActor final class SaleItemsRepository: ObservableObject {

    private let ditto: Ditto
    var store: DittoStore { ditto.store }
    private var sync: DittoSync { ditto.sync }

    private var subscription: DittoSyncSubscription?
    private var locationSubscription = AnyCancellable({})

    init(ditto: Ditto, locationPublisher: AnyPublisher<String?, Never>) {
        self.ditto = ditto
        locationSubscription = locationPublisher
            .removeDuplicates()
            .sink { [weak self] locationId in
                self?.setActiveLocation(locationId)
            }
    }

    private func setActiveLocation(_ locationId: String?) {
        subscription?.cancel()
        subscription = nil
        guard let locationId else { return }

        // Sync stays active across tabs; local query lifetimes belong to the visible UI.
        // https://docs.ditto.live/sdk/latest/crud/observing-data-changes
        subscription = try! sync.registerSubscription(
            query: """
                SELECT * FROM \(SaleItem.collectionName)
                WHERE _id.locationId = :locationId
                """,
            arguments: ["locationId": locationId]
        )
    }

    nonisolated static let catalogQuery = """
        SELECT * FROM \(SaleItem.collectionName)
        WHERE _id.locationId = :locationId
        ORDER BY name
        """

    func observeLocationSaleItems(_ locationId: String) -> AnyPublisher<[SaleItem], Never> {
        store.observePublisher(query: Self.catalogQuery, arguments: ["locationId": locationId], mapTo: SaleItem.self)

    }

    func create(_ payload: SaleItemCreation) async throws { try await SaleItemCommands.create(payload, store: store) }
    func create(_ payload: SaleItemCreation, photo: PreparedPhoto?) async throws {
        let attachment: DittoAttachment?
        if let photo {
            attachment = try await PhotoAttachments.importPhoto(photo.data, mimeType: photo.mimeType, store: store)
        } else {
            attachment = nil
        }
        try await SaleItemCommands.create(payload, store: store, image: attachment)
    }
    func edit(_ edit: SaleItemEdit) async throws {
        let change: PhotoAttachments.Change
        switch edit.photo {
        case .keep: change = .keep
        case .remove: change = .remove
        case .replace(let photo):
            change = .replace(
                try await PhotoAttachments.importPhoto(photo.data, mimeType: photo.mimeType, store: store))
        }
        try await SaleItemCommands.edit(edit, image: change, store: store)
    }
    func delete(_ id: DocumentID) async throws { try await SaleItemCommands.delete(id, store: store) }

    func updateMetadata(_ metadata: SaleItemMetadata) async throws { try await SaleItemCommands.updateMetadata(metadata, store: store) }
    func increment(_ delta: Int64, id: DocumentID) async throws { try await SaleItemCommands.increment(delta, id: id, store: store) }
    func restart(_ quantity: Int64, id: DocumentID) async throws { try await SaleItemCommands.restart(quantity, id: id, store: store) }
}
