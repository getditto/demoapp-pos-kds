import Combine
import Foundation

@MainActor final class ItemEditModel: ObservableObject, Identifiable {
    @Published var draft: ItemFormDraft
    @Published private(set) var attemptedSave = false
    @Published private(set) var isSubmitting = false
    @Published private(set) var isFinished = false
    nonisolated let id: DocumentID
    let originalName: String
    private let currentLocation: () -> String?
    private let save: (SaleItemEdit) async throws -> Void
    private let delete: (DocumentID) async throws -> Void

    init(item: SaleItem, currentLocation: @escaping () -> String?, save: @escaping (SaleItemEdit) async throws -> Void, delete: @escaping (DocumentID) async throws -> Void) {
        id = item.documentId; originalName = item.name
        draft = ItemFormDraft(item: item)
        self.currentLocation = currentLocation; self.save = save; self.delete = delete
    }

    var presentation: ItemFormPresentation { ItemFormPresentation(draft: draft, kind: .edit, attemptedSave: attemptedSave, isSubmitting: isSubmitting) }
    func cancel() { if !isSubmitting { isFinished = true } }

    func submit() async throws -> Bool {
        guard !isSubmitting, !isFinished, draft.id == id, currentLocation() == id.locationId else { return false }
        attemptedSave = true
        guard let metadata = draft.metadata else { return false }
        let quantity = draft.quantityWasEdited ? QuantityEdit(id: id, text: draft.quantity).value : nil
        guard !draft.quantityWasEdited || quantity != nil else { return false }
        let edit = SaleItemEdit(metadata: metadata, quantity: quantity, photo: draft.photo.edit)
        isSubmitting = true
        defer { isSubmitting = false }
        try await save(edit)
        isFinished = true
        return true
    }

    func deleteItem() async throws -> Bool {
        guard !isSubmitting, !isFinished, draft.id == id, currentLocation() == id.locationId else { return false }
        isSubmitting = true
        defer { isSubmitting = false }
        try await delete(id)
        isFinished = true
        return true
    }
}
