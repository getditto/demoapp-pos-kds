import AppUI
import DittoSwift
import SwiftUI

enum ItemFormKind { case create, edit }

struct ItemFormPresentation {
    let kind: ItemFormKind
    let isSubmitting: Bool
    let nameError: String?
    let priceError: String?
    let quantityError: String?
    var title: String { kind == .create ? "New item" : "Edit item" }
    var quantityLabel: String { kind == .create ? "Initial quantity" : "Quantity" }
    var action: String { kind == .create ? "Create item" : "Save changes" }

    init(draft: ItemFormDraft, kind: ItemFormKind, showValidation: Bool, isSubmitting: Bool) {
        self.kind = kind
        self.isSubmitting = isSubmitting
        nameError = showValidation ? draft.nameError : nil
        priceError = showValidation ? draft.priceError : nil
        quantityError = showValidation && (kind == .create || draft.quantityWasEdited) ? draft.quantityError : nil
    }
}

struct ItemFormFields: View {
    @Binding var draft: ItemFormDraft
    let presentation: ItemFormPresentation
    var photoStore: DittoStore? = nil
    @FocusState private var focusedField: Field?
    private enum Field { case name, price, quantity }

    var body: some View {
        ScrollView {
            VStack(spacing: AppLayout.padding) {
                AppField("Item name", error: presentation.nameError) {
                    TextField("Item name", text: $draft.name).focused($focusedField, equals: .name)
                        .textInputAutocapitalization(.words).submitLabel(.next).onSubmit { focusedField = .price }
                }
                AppField("Price (USD)", error: presentation.priceError) {
                    AppTextInput("0.00", text: Binding(get: { draft.price }, set: { draft.updatePrice($0) }))
                        .keyboardType(.decimalPad)
                        .focused($focusedField, equals: .price).accessibilityLabel("Price (USD)")
                }
                AppField(presentation.quantityLabel, error: presentation.quantityError) {
                    AppTextInput("0", text: Binding(get: { draft.quantity }, set: { draft.updateQuantity($0) }))
                        .keyboardType(.numberPad)
                        .focused($focusedField, equals: .quantity).accessibilityLabel(presentation.quantityLabel)
                }
                ItemPhotoInput(draft: $draft.photo, store: photoStore, owner: draft.id).padding(.top, AppLayout.padding)
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .onChange(of: presentation.isSubmitting) { if $0 { focusedField = nil } }
        .toolbar {
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button("Done") { focusedField = nil }
            }
        }
    }
}
