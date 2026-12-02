import XCTest

@MainActor final class ItemEditTests: XCTestCase {
    private let id = DocumentID(id: "coffee", locationId: "A")
    private func item(quantity: Int64 = 2, image: PhotoReference? = nil) -> SaleItem {
        SaleItem(documentId: id, name: "Coffee", price: Price(cents: 195), quantity: quantity, image: image)
    }

    func testSaveRequiresValidChangesAndDisablesAgainWhenMetadataIsReverted() async throws {
        var writes: [SaleItemEdit] = []
        let model = ItemEditModel(item: item(quantity: -2), currentLocation: { "A" }, save: { writes.append($0) }, delete: { _ in })
        XCTAssertFalse(model.canSave)
        let unchanged = try await model.submit()
        XCTAssertFalse(unchanged)
        model.draft.name = " "
        XCTAssertFalse(model.canSave)
        XCTAssertNotNil(model.presentation.nameError)
        model.draft.name = "Renamed"
        XCTAssertTrue(model.canSave)
        XCTAssertNil(model.presentation.quantityError)
        model.draft.price = "-1"
        XCTAssertFalse(model.canSave)
        XCTAssertNotNil(model.presentation.priceError)
        model.draft.price = "0"
        XCTAssertTrue(model.canSave)
        model.draft.name = "Coffee"
        model.draft.price = ItemPriceInput.text(Price(cents: 195))
        XCTAssertFalse(model.canSave)
        let reverted = try await model.submit()
        XCTAssertFalse(reverted)
        XCTAssertTrue(writes.isEmpty)
    }

    func testQuantityInputRejectsSignsAndFractionsWhileAllowingReceivedNegativeStockToBeErased() async throws {
        var creation = ItemFormDraft(id: id)
        for text in ["-5", "+5", "1.5", " 2", "1e3", "\u{FF15}"] {
            creation.updateQuantity(text)
            XCTAssertEqual(creation.quantity, "0", text)
            XCTAssertFalse(creation.quantityWasEdited)
        }
        var writes: [SaleItemEdit] = []
        let model = ItemEditModel(item: item(quantity: -123), currentLocation: { "A" }, save: { writes.append($0) }, delete: { _ in })
        model.draft.updateQuantity("-124")
        XCTAssertEqual(model.draft.quantity, "-123")
        XCTAssertFalse(model.canSave)
        for text in ["-13", "-", "", "9223372036854775808"] {
            model.draft.updateQuantity(text)
            XCTAssertEqual(model.draft.quantity, text)
            XCTAssertFalse(model.canSave)
            XCTAssertNotNil(model.presentation.quantityError)
        }
        model.draft.updateQuantity("0")
        XCTAssertTrue(model.canSave)
        let saved = try await model.submit()
        XCTAssertTrue(saved)
        XCTAssertEqual(writes.first?.quantity, 0)
        XCTAssertFalse(model.canSave)
    }

    func testRetypingTheOpeningQuantityIsAnIntentionalRestart() async throws {
        var writes: [SaleItemEdit] = []
        let model = ItemEditModel(item: item(), currentLocation: { "A" }, save: { writes.append($0) }, delete: { _ in })
        model.draft.updateQuantity("2")
        XCTAssertTrue(model.canSave)
        let saved = try await model.submit()
        XCTAssertTrue(saved)
        XCTAssertEqual(writes.first?.quantity, 2)
    }

    func testMetadataOnlySaveOmitsUntouchedPositiveAndNegativeQuantities() async throws {
        for quantity in [Int64(2), -2] {
            var writes: [SaleItemEdit] = []
            let model = ItemEditModel(item: item(quantity: quantity), currentLocation: { "A" }, save: { writes.append($0) }, delete: { _ in XCTFail("Unexpected delete") })
            model.draft.name = "  Free sample  "
            model.draft.price = "0"
            XCTAssertFalse(model.draft.quantityWasEdited)
            XCTAssertTrue(writes.isEmpty)
            let saved = try await model.submit()
            XCTAssertTrue(saved)
            XCTAssertEqual(writes.count, 1)
            XCTAssertEqual(writes[0].metadata.documentId, id)
            XCTAssertEqual(writes[0].metadata.name, "Free sample")
            XCTAssertEqual(writes[0].metadata.price.amount, 0)
            XCTAssertNil(writes[0].quantity)
            XCTAssertNil(model.presentation.quantityError)
            guard case .keep = writes[0].photo else { return XCTFail("Unchanged photo was rewritten") }
        }
    }

    func testExplicitQuantityAndIdentityValidateBeforeAnyWrite() async throws {
        var location = "A"
        var writes: [SaleItemEdit] = []
        let model = ItemEditModel(item: item(quantity: -2), currentLocation: { location }, save: { writes.append($0) }, delete: { _ in })
        for value in ["-2", "", "-1", "1.5", "9223372036854775808"] {
            model.draft.quantity = value
            let saved = try await model.submit()
            XCTAssertFalse(saved, value)
            XCTAssertNotNil(model.presentation.quantityError)
        }
        model.draft.quantity = "0"
        model.draft.name = " "
        var saved = try await model.submit()
        XCTAssertFalse(saved)
        XCTAssertNotNil(model.presentation.nameError)
        model.draft.name = "Coffee"
        model.draft.price = "-1"
        saved = try await model.submit()
        XCTAssertFalse(saved)
        XCTAssertNotNil(model.presentation.priceError)
        model.draft.price = "0"
        location = "B"
        saved = try await model.submit()
        XCTAssertFalse(saved)
        let deletedElsewhere = try await model.deleteItem()
        XCTAssertFalse(deletedElsewhere)
        location = "A"
        let original = model.draft
        var moved = ItemFormDraft(id: DocumentID(id: id.id, locationId: "B"))
        moved.name = "Moved"; moved.price = "0"
        model.draft = moved
        saved = try await model.submit()
        XCTAssertFalse(saved)
        XCTAssertTrue(writes.isEmpty)
        model.draft = original
        saved = try await model.submit()
        XCTAssertTrue(saved)
        XCTAssertEqual(writes.first?.quantity, 0)
        XCTAssertEqual(writes.first?.metadata.documentId, id)
    }

    func testPhotoReplaceRemoveAndCancelStayLocalUntilSave() async throws {
        let reference = PhotoReference(id: "original", len: 42, metadata: [:])
        let prepared = PreparedPhoto(data: Data([1, 2, 3]), pixelSize: 1)
        var writes: [SaleItemEdit] = []
        func model() -> ItemEditModel { ItemEditModel(item: item(image: reference), currentLocation: { "A" }, save: { writes.append($0) }, delete: { _ in }) }
        let canceled = model()
        XCTAssertEqual(canceled.draft.photo.reference, reference)
        canceled.draft.photo.select(prepared)
        XCTAssertNil(canceled.draft.photo.reference)
        canceled.cancel()
        let savedCanceled = try await canceled.submit()
        XCTAssertFalse(savedCanceled)
        XCTAssertTrue(writes.isEmpty)
        let replacement = model()
        replacement.draft.photo.select(prepared)
        let savedReplacement = try await replacement.submit()
        XCTAssertTrue(savedReplacement)
        guard case .replace(let photo) = writes[0].photo else { return XCTFail("Replacement intent was lost") }
        XCTAssertEqual(photo.data, prepared.data)
        XCTAssertNil(writes[0].quantity)
        let removal = model()
        removal.draft.photo.remove()
        XCTAssertFalse(removal.draft.photo.hasPhoto)
        let savedRemoval = try await removal.submit()
        XCTAssertTrue(savedRemoval)
        guard case .remove = writes[1].photo else { return XCTFail("Remove intent was lost") }
        let withoutPhoto = ItemEditModel(item: item(), currentLocation: { "A" }, save: { writes.append($0) }, delete: { _ in })
        withoutPhoto.draft.photo.select(prepared)
        XCTAssertTrue(withoutPhoto.canSave)
        withoutPhoto.draft.photo.remove()
        XCTAssertFalse(withoutPhoto.canSave)
        let savedNoChange = try await withoutPhoto.submit()
        XCTAssertFalse(savedNoChange)
        XCTAssertEqual(writes.count, 2)
    }

    func testSaveAndDeleteShareOneGuardAndFailureRetainsTheDraft() async throws {
        enum Failure: Error { case write }
        let started = expectation(description: "Save started")
        let gate = AsyncStream<Void>.makeStream()
        defer { gate.continuation.finish() }
        var fail = true
        var saves = 0
        var deletes = 0
        let model = ItemEditModel(item: item(), currentLocation: { "A" }, save: { _ in
            if fail { throw Failure.write }
            saves += 1; started.fulfill()
            for await _ in gate.stream { break }
        }, delete: { _ in deletes += 1 })
        model.draft.name = "Draft retained"
        do { _ = try await model.submit(); XCTFail("Injected failure swallowed") } catch Failure.write { }
        XCTAssertEqual(model.draft.name, "Draft retained")
        XCTAssertFalse(model.isSubmitting)
        XCTAssertFalse(model.isFinished)
        fail = false
        let saving = Task { try await model.submit() }
        await fulfillment(of: [started], timeout: 5)
        XCTAssertFalse(model.canSave)
        let duplicate = Task { try await model.submit() }
        let deleting = Task { try await model.deleteItem() }
        await Task.yield()
        model.cancel()
        XCTAssertFalse(model.isFinished)
        gate.continuation.finish()
        let saved = try await saving.value
        let repeated = try await duplicate.value
        let deleted = try await deleting.value
        XCTAssertTrue(saved)
        XCTAssertFalse(repeated)
        XCTAssertFalse(deleted)
        XCTAssertEqual(saves, 1)
        XCTAssertEqual(deletes, 0)
    }
}
