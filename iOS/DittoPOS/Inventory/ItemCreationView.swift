import AppUI
import SwiftUI

struct ItemCreationView: View {
    @ObservedObject var model: ItemCreationModel
    let onFinish: () -> Void
    var onCancel: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: AppLayout.padding) {
            ItemFormFields(draft: $model.draft, presentation: model.presentation)
            HStack(spacing: AppLayout.mediumGap) {
                if let onCancel {
                    Button(action: onCancel) { Text("Cancel").frame(maxWidth: .infinity) }.buttonStyle(
                        AppButtonStyle(.secondary))
                }
                Button {
                    Task { if try await model.submit() { onFinish() } }
                } label: {
                    Text(model.presentation.action).frame(maxWidth: .infinity)
                }.buttonStyle(AppButtonStyle())
            }.disabled(model.isSubmitting).interactiveDismissDisabled(model.isSubmitting)
        }
        .padding(AppLayout.padding).background(AppColors.background).disabled(model.isSubmitting)
        .interactiveDismissDisabled(model.isSubmitting)
    }
}
