import Combine
import Foundation

struct NewItemDraft {
    let id: DocumentID
    var name = ""
    var price = ""
    var quantity = "0"
    var photo: PreparedPhoto?

    mutating func updatePrice(_ text: String) {
        guard ItemPriceInput.acceptsInput(text) else { return }
        price = text
    }

    mutating func updateQuantity(_ text: String) {
        guard QuantityEdit(id: id, text: quantity).acceptsInput(text) else { return }
        quantity = text
    }

    var nameError: String? {
        name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Enter an item name." : nil
    }
    var priceError: String? {
        ItemPriceInput.cents(price) == nil ? "Enter a USD price of 0 or more, with up to two decimal places." : nil
    }
    var quantityError: String? { QuantityEdit(id: id, text: quantity).error }
    var payload: SaleItemCreation? {
        guard nameError == nil, let cents = ItemPriceInput.cents(price),
            let quantity = QuantityEdit(id: id, text: quantity).value
        else { return nil }
        return SaleItemCreation(
            metadata: SaleItemMetadata(
                documentId: id, name: name.trimmingCharacters(in: .whitespacesAndNewlines), price: Price(cents: cents)),
            initialQuantity: quantity)
    }
}

enum ItemPriceInput {
    private static var currentDecimalSeparator: String { Locale.current.decimalSeparator ?? "." }

    // Android's existing Price.amount stores cents in a 32-bit Int.
    private static let maximumCents = Decimal(Int32.max)

    static func acceptsInput(_ text: String, decimalSeparator: String = ItemPriceInput.currentDecimalSeparator) -> Bool
    {
        let normalized = text.replacingOccurrences(of: decimalSeparator, with: ".")
        return normalized.range(of: #"[0-9]*(\.[0-9]{0,2})?"#, options: .regularExpression)
            == normalized.startIndex..<normalized.endIndex
    }

    static func cents(_ text: String, decimalSeparator: String = ItemPriceInput.currentDecimalSeparator) -> Int? {
        let normalized = text.replacingOccurrences(of: decimalSeparator, with: ".")
        guard normalized != ".", let dollars = Decimal(string: normalized) else { return nil }
        let cents = dollars * 100
        guard cents >= 0, cents <= maximumCents else { return nil }
        return NSDecimalNumber(decimal: cents).intValue
    }
}

@MainActor final class ItemCreationModel: ObservableObject, Identifiable {
    @Published var draft: NewItemDraft
    @Published private(set) var attemptedSave = false
    @Published private(set) var isSubmitting = false
    @Published private(set) var isFinished = false
    private let currentLocation: () -> String?
    private let create: (SaleItemCreation, PreparedPhoto?) async throws -> Void
    nonisolated let id: DocumentID

    init(
        locationId: String, currentLocation: @escaping () -> String?,
        create: @escaping (SaleItemCreation, PreparedPhoto?) async throws -> Void
    ) {
        let id = DocumentID(id: UUID().uuidString, locationId: locationId)
        self.id = id
        draft = NewItemDraft(id: id)
        self.currentLocation = currentLocation
        self.create = create
    }

    func cancel() { if !isSubmitting { isFinished = true } }

    func submit() async throws -> Bool {
        guard !isSubmitting, !isFinished, currentLocation() == draft.id.locationId else { return false }
        attemptedSave = true
        guard let payload = draft.payload else { return false }
        let photo = draft.photo
        isSubmitting = true
        defer { isSubmitting = false }
        try await create(payload, photo)
        isFinished = true
        return true
    }
}
