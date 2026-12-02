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

    mutating func updateQuantity(_ text: String) {
        guard QuantityEdit(id: id, text: quantity).acceptsInput(text) else { return }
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
    // Android stores Price.amount as a 32-bit Int; accept the same range on both platforms.
    private static let maximumCents = Int(Int32.max)
    private static let centsPerDollar = 100

    static func text(_ price: Price) -> String {
        "\(price.amount / 100)\(Locale.current.decimalSeparator ?? ".")\(String(format: "%02d", price.amount % 100))"
    }

    static func cents(_ text: String, decimalSeparator: String = Locale.current.decimalSeparator ?? ".") -> Int? {
        let normalized = text.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: decimalSeparator, with: ".")
        guard normalized.contains(where: \.isNumber),
            normalized.range(of: #"^[0-9]*(\.[0-9]{0,2})?$"#, options: .regularExpression) != nil,
            let dollars = Decimal(string: normalized, locale: Locale(identifier: "en_US_POSIX"))
        else { return nil }
        let cents = dollars * Decimal(centsPerDollar)
        guard cents <= Decimal(maximumCents) else { return nil }
        return NSDecimalNumber(decimal: cents).intValue
    }
}
