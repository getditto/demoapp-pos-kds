import AppUI
import SwiftUI

struct ItemCreationView: View {
    @ObservedObject var model: ItemCreationModel
    let onFinish: () -> Void
    var onCancel: (() -> Void)? = nil
    @FocusState private var focusedField: Field?
    private enum Field { case name, price, quantity }

    var body: some View {
        VStack(spacing: AppLayout.padding) {
            ScrollView {
                VStack(spacing: AppLayout.padding) {
                    AppField("Item name", error: model.attemptedSave ? model.draft.nameError : nil) {
                        TextField("Item name", text: $model.draft.name).focused($focusedField, equals: .name)
                            .textInputAutocapitalization(.words).submitLabel(.next)
                            .onSubmit { focusedField = .price }
                    }
                    AppField("Price (USD)", error: model.attemptedSave ? model.draft.priceError : nil) {
                        AppTextInput(
                            "0.00", text: Binding(get: { model.draft.price }, set: { model.draft.updatePrice($0) })
                        ).keyboardType(.decimalPad)
                            .focused($focusedField, equals: .price)
                            .accessibilityLabel("Price (USD)")
                    }
                    AppField("Initial quantity", error: model.attemptedSave ? model.draft.quantityError : nil) {
                        AppTextInput(
                            "0", text: Binding(get: { model.draft.quantity }, set: { model.draft.updateQuantity($0) })
                        ).keyboardType(.numberPad)
                            .focused($focusedField, equals: .quantity)
                            .accessibilityLabel("Initial quantity")
                    }
                    ItemPhotoInput(photo: $model.draft.photo).padding(.top, AppLayout.padding)
                }
            }
            .scrollDismissesKeyboard(.interactively)
            HStack(spacing: AppLayout.mediumGap) {
                if let onCancel {
                    Button(action: onCancel) { Text("Cancel").frame(maxWidth: .infinity) }.buttonStyle(
                        AppButtonStyle(.secondary))
                }
                Button {
                    focusedField = nil
                    Task { if try await model.submit() { onFinish() } }
                } label: {
                    Text("Create item").frame(maxWidth: .infinity)
                }
                .buttonStyle(AppButtonStyle())
            }.disabled(model.isSubmitting)
        }
        .padding(AppLayout.padding)
        .background(AppColors.background)
        .disabled(model.isSubmitting)
        .toolbar {
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button("Done") { focusedField = nil }
            }
        }
    }
}
