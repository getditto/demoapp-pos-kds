import AppUI
import SwiftUI
import UIKit
import XCTest

@MainActor enum ItemFormTestHost {
    static func withFields<Content: View>(
        in content: Content,
        perform: @MainActor ((name: UITextField, price: UITextField, quantity: UITextField)) async throws -> Void
    ) async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        window.frame = scene.coordinateSpace.bounds
        let host = UIHostingController(rootView: BrandTheme { content })
        window.rootViewController = host
        window.makeKeyAndVisible()
        defer {
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }
        var inputs: [UITextField] = []
        for _ in 0..<100 {
            host.view.layoutIfNeeded()
            inputs = textFields(in: host.view)
            if inputs.count == 3 { break }
            try await Task.sleep(for: .milliseconds(10))
        }
        try await perform(
            (
                name: XCTUnwrap(inputs.first { $0.placeholder == "Item name" }),
                price: XCTUnwrap(inputs.first { $0.placeholder == "0.00" }),
                quantity: XCTUnwrap(inputs.first { $0.placeholder == "0" })
            ))
    }

    static func replace(_ field: UITextField, with text: String) async throws {
        field.becomeFirstResponder()
        field.selectedTextRange = field.textRange(from: field.beginningOfDocument, to: field.endOfDocument)
        if text.isEmpty { field.deleteBackward() } else { field.insertText(text) }
        try await Task.sleep(for: .milliseconds(50))
    }

    private static func textFields(in view: UIView) -> [UITextField] {
        if let field = view as? UITextField { return [field] }
        return view.subviews.flatMap { textFields(in: $0) }
    }
}
