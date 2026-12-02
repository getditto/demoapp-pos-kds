import AppUI
import DittoSwift
import SwiftUI

struct ItemEditView: View {
    @ObservedObject var model: ItemEditModel
    let photoStore: DittoStore
    let onFinish: () -> Void
    var onCancel: (() -> Void)? = nil
    @State private var confirmsDelete = false

    var body: some View {
        VStack(spacing: AppLayout.padding) {
            ItemFormFields(draft: $model.draft, presentation: model.presentation, photoStore: photoStore)
            HStack(spacing: AppLayout.mediumGap) {
                if let onCancel {
                    Button(action: onCancel) { Text("Cancel").frame(maxWidth: .infinity) }.buttonStyle(
                        AppButtonStyle(.secondary))
                }
                Button {
                    Task { if try await model.submit() { onFinish() } }
                } label: {
                    Text(model.presentation.action).frame(maxWidth: .infinity)
                }.buttonStyle(AppButtonStyle()).disabled(!model.canSave)
            }
            Button("Delete item", role: .destructive) { confirmsDelete = true }
                .buttonStyle(AppButtonStyle(.text)).frame(maxWidth: .infinity)
        }
        .padding(AppLayout.padding).background(AppColors.background).disabled(model.isSubmitting)
        .interactiveDismissDisabled(model.isSubmitting)
        .alert("Delete \(model.originalName)?", isPresented: $confirmsDelete) {
            Button("Cancel", role: .cancel) {}
            Button("Delete item", role: .destructive) { Task { if try await model.deleteItem() { onFinish() } } }
        } message: {
            Text("This item will be removed from this location.")
        }
    }
}
