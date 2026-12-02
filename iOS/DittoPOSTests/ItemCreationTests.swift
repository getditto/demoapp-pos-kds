import Combine
import DittoSwift
import UIKit
import XCTest

@MainActor final class ItemCreationTests: XCTestCase {
    func testDraftValidatesExactUSDAndWholeQuantityBeforeCreatingAnything() async throws {
        var writes: [SaleItemCreation] = []
        let model = ItemCreationModel(
            locationId: "A", currentLocation: { "A" }, create: { payload, _ in writes.append(payload) })
        model.draft.name = "  Free sample  "
        model.draft.price = "0"
        model.draft.quantity = "12"
        XCTAssertTrue(writes.isEmpty)
        XCTAssertEqual(model.draft.payload?.metadata.name, "Free sample")
        XCTAssertEqual(model.draft.payload?.initialQuantity, 12)
        for invalid in ["", ".", "-1", "1.234", "1.230", "1.2.3", "1e2", "NaN", "21474836.48", "999999999999999999999999"] {
            model.draft.price = invalid
            let saved = try await model.submit()
            XCTAssertFalse(saved, invalid)
            XCTAssertNotNil(model.draft.priceError, invalid)
        }
        model.draft.price = "0.50"
        for invalid in ["", "-1", "1.5", "9223372036854775808"] {
            model.draft.quantity = invalid
            XCTAssertNil(model.draft.payload, invalid)
            XCTAssertNotNil(model.draft.quantityError, invalid)
        }
        XCTAssertEqual(ItemPriceInput.cents("21474836.47", decimalSeparator: "."), 2_147_483_647)
        XCTAssertEqual(ItemPriceInput.cents("1,25", decimalSeparator: ","), 125)
        for (input, cents) in [("0.01", 1), ("0.10", 10), ("8.50", 850), (".50", 50), ("8.", 800)] {
            XCTAssertEqual(ItemPriceInput.cents(input, decimalSeparator: "."), cents, input)
        }
        model.cancel()
        XCTAssertTrue(writes.isEmpty)
        let canceled = try await model.submit()
        XCTAssertFalse(canceled)
    }

    func testSubmissionUsesCapturedLocationAndOnlyWritesOnceWhileAwaiting() async throws {
        var location = "A"
        var writes: [SaleItemCreation] = []
        let wrongLocationModel = ItemCreationModel(
            locationId: "A", currentLocation: { location }, create: { payload, _ in writes.append(payload) })
        wrongLocationModel.draft.name = "Coffee"
        wrongLocationModel.draft.price = "1.95"
        location = "B"
        let wrongLocation = try await wrongLocationModel.submit()
        XCTAssertFalse(wrongLocation)
        XCTAssertTrue(writes.isEmpty)
        location = "A"
        let started = expectation(description: "Local item creation started")
        let gate = AsyncStream<Void>.makeStream()
        defer { gate.continuation.finish() }
        let model = ItemCreationModel(
            locationId: "A", currentLocation: { location },
            create: { payload, _ in
                writes.append(payload)
                started.fulfill()
                for await _ in gate.stream { break }
            })
        model.draft.name = "Coffee"
        model.draft.price = "1.95"
        model.draft.quantity = "0"
        let saving = Task { try await model.submit() }
        await fulfillment(of: [started], timeout: 5)
        let duplicate = Task { try await model.submit() }
        await Task.yield()
        model.cancel()
        XCTAssertFalse(model.isFinished)
        gate.continuation.finish()
        let saved = try await saving.value
        XCTAssertTrue(saved)
        let duplicated = try await duplicate.value
        XCTAssertFalse(duplicated)
        let repeated = try await model.submit()
        XCTAssertFalse(repeated)
        XCTAssertEqual(writes.count, 1)
        XCTAssertEqual(writes.first?.metadata.documentId, model.draft.id)
        XCTAssertEqual(writes.first?.metadata.documentId.locationId, "A")
        XCTAssertEqual(writes.first?.initialQuantity, 0)
    }

    func testCreatePersistsOptionalPhotoAndInitialStockTogetherAtTheFormLocation() async throws {
        try await TestDitto.withInstance { ditto in
            let repository = SaleItemsRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            for withPhoto in [false, true] {
                let model = ItemCreationModel(locationId: "A", currentLocation: { "A" }, create: repository.create)
                model.draft.name = withPhoto ? "Photo item" : "No photo item"
                model.draft.price = "0"
                model.draft.quantity = "12"
                if withPhoto { model.draft.photo = try PhotoPreparation.prepare(PhotoTestImages.png(.red)) }
                let id = model.draft.id
                let query =
                    "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId"
                let args = ["id": id.id, "locationId": id.locationId]
                let before = try await ditto.store.execute(query: query, arguments: args)
                XCTAssertTrue(before.items.isEmpty)
                let saved = try await model.submit()
                XCTAssertTrue(saved)
                let result = try await ditto.store.execute(query: query, arguments: args)
                let items: [SaleItem] = result.decodeOrSkip()
                let item = try XCTUnwrap(items.first)
                XCTAssertEqual(item.documentId, id)
                XCTAssertEqual(item.quantity, 12)
                XCTAssertEqual(item.price.amount, 0)
                XCTAssertEqual(item.image != nil, withPhoto)
                try await repository.increment(-2, id: id)
                let updated = try await ditto.store.execute(query: query, arguments: args)
                let decoded: [SaleItem] = updated.decodeOrSkip()
                XCTAssertEqual(decoded.first?.quantity, 10)
                XCTAssertEqual(decoded.first?.image, item.image)
            }
        }
    }

    func testCropGesturesStayInsideTheImageAndMatchTheExportRectangle() throws {
        var model = PhotoCropModel(width: 400, height: 200)
        model.adjust(panX: 50, viewport: 200)
        XCTAssertEqual(model.crop.centerX, 0.375, accuracy: 0.0001)
        XCTAssertEqual(try model.crop.rectangle(width: 400, height: 200), CGRect(x: 50, y: 0, width: 200, height: 200))
        XCTAssertEqual(model.imageOffset(in: 200).width, 50, accuracy: 0.0001)
        model.adjust(panX: 100_000, panY: -100_000, viewport: 200, zoom: 2)
        XCTAssertEqual(try model.crop.rectangle(width: 400, height: 200), CGRect(x: 0, y: 100, width: 100, height: 100))
        model.adjust(viewport: 200, zoom: 0.001)
        XCTAssertEqual(model.crop.zoom, 1)
        let crop = try model.crop.rectangle(width: 400, height: 200)
        XCTAssertGreaterThanOrEqual(crop.minX, 0)
        XCTAssertLessThanOrEqual(crop.maxX, 400)
        XCTAssertEqual(crop.minY, 0)
    }
}