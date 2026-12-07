import Combine
import Foundation

@MainActor final class ItemCreationModel: ObservableObject, Identifiable {
    @Published var draft: ItemFormDraft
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
        draft = ItemFormDraft(id: id)
        self.currentLocation = currentLocation
        self.create = create
    }

    var presentation: ItemFormPresentation {
        ItemFormPresentation(draft: draft, kind: .create, showValidation: attemptedSave, isSubmitting: isSubmitting)
    }

    func cancel() { if !isSubmitting { isFinished = true } }

    func submit() async throws -> Bool {
        guard !isSubmitting, !isFinished, draft.id == id, currentLocation() == id.locationId else { return false }
        attemptedSave = true
        guard let payload = draft.payload else { return false }
        let photo = draft.photo.selected
        isSubmitting = true
        defer { isSubmitting = false }
        try await create(payload, photo)
        isFinished = true
        return true
    }
}
