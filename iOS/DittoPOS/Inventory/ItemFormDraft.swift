import Foundation

struct ItemFormDraft {
    let id: DocumentID
    var name = ""
    var price = ""
    var quantity = "0" { didSet { quantityWasEdited = true } }
    var quantityWasEdited = false
    var photo = ItemPhotoDraft()

    init(id: DocumentID) { self.id = id }

    init(item: SaleItem) {
        id = item.documentId
        name = item.name
        price = ItemPriceInput.text(item.price)
        quantity = String(item.quantity)
        photo = ItemPhotoDraft(original: item.image)
    }

    func hasChanges(from original: ItemFormDraft) -> Bool {
        metadata != original.metadata || quantityWasEdited || photo.selected != nil
            || (photo.isRemoved && original.photo.original != nil)
    }

    mutating func updatePrice(_ text: String) {
        guard ItemPriceInput.acceptsInput(text) else { return }
        price = text
    }

    mutating func updateQuantity(_ text: String) {
        guard text != quantity, QuantityEdit(id: id, text: quantity).acceptsInput(text) else { return }
        quantity = text
    }

    var metadata: SaleItemMetadata? {
        guard nameError == nil, let cents = ItemPriceInput.cents(price) else { return nil }
        return SaleItemMetadata(
            documentId: id, name: name.trimmingCharacters(in: .whitespacesAndNewlines), price: Price(cents: cents))
    }

    var nameError: String? {
        name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Enter an item name." : nil
    }
    var priceError: String? {
        ItemPriceInput.cents(price) == nil ? "Enter a USD price of 0 or more, with up to two decimal places." : nil
    }
    var quantityError: String? { QuantityEdit(id: id, text: quantity).error }
    var payload: SaleItemCreation? {
        guard let metadata, let quantity = QuantityEdit(id: id, text: quantity).value else { return nil }
        return SaleItemCreation(metadata: metadata, initialQuantity: quantity)
    }
}

enum ItemPriceInput {
    private static var currentDecimalSeparator: String { Locale.current.decimalSeparator ?? "." }
    private static let maximumCents = Decimal(Int.max)

    static func text(_ price: Price) -> String {
        "\(price.amount / 100)\(currentDecimalSeparator)\(String(format: "%02d", price.amount % 100))"
    }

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
