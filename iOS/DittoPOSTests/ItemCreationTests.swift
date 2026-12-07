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
        model.draft.updatePrice("8.50")
        for invalid in ["-1", "+2", "1.234", "1.230", "1.2.3", "1e2", "NaN", " 2", "8.50\n"] {
            model.draft.updatePrice(invalid)
            XCTAssertEqual(model.draft.price, "8.50", invalid)
            XCTAssertEqual(model.draft.payload?.metadata.price.amount, 850, invalid)
        }
        for incomplete in ["", ".", "92233720368547758.08", "999999999999999999999999"] {
            model.draft.updatePrice(incomplete)
            let saved = try await model.submit()
            XCTAssertFalse(saved, incomplete)
            XCTAssertNotNil(model.draft.priceError, incomplete)
        }
        model.draft.updatePrice("0.50")
        for invalid in ["-1", "1.5", "+2", "1e3", " 2"] {
            model.draft.updateQuantity(invalid)
            XCTAssertEqual(model.draft.quantity, "12", invalid)
        }
        for incomplete in ["", "9223372036854775808"] {
            model.draft.updateQuantity(incomplete)
            XCTAssertNil(model.draft.payload, incomplete)
            XCTAssertNotNil(model.draft.quantityError, incomplete)
        }
        XCTAssertTrue(ItemPriceInput.acceptsInput("1,25", decimalSeparator: ","))
        XCTAssertFalse(ItemPriceInput.acceptsInput("1,234", decimalSeparator: ","))
        XCTAssertEqual(ItemPriceInput.cents("92233720368547758.07", decimalSeparator: "."), Int.max)
        XCTAssertEqual(ItemPriceInput.cents("1,25", decimalSeparator: ","), 125)
        for (input, cents) in [
            ("0.01", 1), ("0.10", 10), ("8.50", 850), (".50", 50), ("8.", 800), ("8", 800), ("8.5", 850),
            ("21474836.48", 2_147_483_648),
        ] {
            XCTAssertEqual(ItemPriceInput.cents(input, decimalSeparator: "."), cents, input)
        }
        model.cancel()
        XCTAssertTrue(writes.isEmpty)
        let canceled = try await model.submit()
        XCTAssertFalse(canceled)
    }

    func testNativeNumericFieldsRejectInvalidReplacementsWithoutWriting() async throws {
        var writes: [SaleItemCreation] = []
        let model = ItemCreationModel(locationId: "A", currentLocation: { "A" }) { payload, _ in writes.append(payload)
        }
        model.draft.name = "Coffee"
        model.draft.updatePrice("8.50")
        model.draft.updateQuantity("12")
        try await ItemFormTestHost.withFields(in: ItemCreationView(model: model, onFinish: {})) { fields in
            fields.name.becomeFirstResponder()
            _ = fields.name.delegate?.textFieldShouldReturn?(fields.name)
            fields.name.sendActions(for: .editingDidEndOnExit)
            try await Task.sleep(for: .milliseconds(50))
            XCTAssertTrue(fields.price.isFirstResponder, "Next should focus the price input")
            for invalid in ["-2.50", "2.500", "2.5.0", "letters"] {
                try await ItemFormTestHost.replace(fields.price, with: invalid)
                XCTAssertEqual(fields.price.text, "8.50", invalid)
                XCTAssertEqual(model.draft.price, "8.50", invalid)
            }
            for invalid in ["-1", "1.5", "letters"] {
                try await ItemFormTestHost.replace(fields.quantity, with: invalid)
                XCTAssertEqual(fields.quantity.text, "12", invalid)
                XCTAssertEqual(model.draft.quantity, "12", invalid)
            }
            try await ItemFormTestHost.replace(fields.quantity, with: "")
            XCTAssertEqual(fields.quantity.text, "")
            try await ItemFormTestHost.replace(fields.quantity, with: "7")
            XCTAssertEqual(fields.quantity.text, "7")
            XCTAssertEqual(model.draft.quantity, "7")
            XCTAssertTrue(writes.isEmpty)
        }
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
                model.draft.price = withPhoto ? "0" : "30000000.01"
                model.draft.quantity = "12"
                if withPhoto { model.draft.photo.select(try PhotoPreparation.prepare(PhotoTestImages.png(.red))) }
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
                XCTAssertEqual(item.price.amount, withPhoto ? 0 : 3_000_000_001)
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
