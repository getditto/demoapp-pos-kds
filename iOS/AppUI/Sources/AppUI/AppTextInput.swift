import SwiftUI

public struct AppTextInput: View {
    private let placeholder: String
    @Binding private var text: String
    @State private var editingText: String

    public init(_ placeholder: String, text: Binding<String>) {
        self.placeholder = placeholder
        _text = text
        _editingText = State(initialValue: text.wrappedValue)
    }

    public var body: some View {
        TextField(
            placeholder,
            text: Binding(
                get: { editingText },
                set: { value in
                    editingText = value
                    text = value
                }
            )
        )
        // A rejected edit must restore the display without resubmitting the old value.
        .onChange(of: editingText) { _ in editingText = text }
        .onChange(of: text) { editingText = $0 }
    }
}
