//
//  POSSplitLayout.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import AppUI
import SwiftUI

enum POSColumnLayout {
    /// Share of the available width given to the current order column.
    static let orderFraction: CGFloat = 0.4

    static func orderWidth(for availableWidth: CGFloat) -> CGFloat {
        max(0, availableWidth) * orderFraction
    }
}

/// Use the available window width so resized windows and safe areas keep both columns visible.
struct POSSplitLayout<Menu: View, Order: View>: View {
    private let menu: Menu
    private let order: Order

    init(@ViewBuilder menu: () -> Menu, @ViewBuilder order: () -> Order) {
        self.menu = menu()
        self.order = order()
    }

    var body: some View {
        GeometryReader { proxy in
            HStack(spacing: AppLayout.expandedPadding) {
                menu
                    .frame(maxWidth: .infinity)

                order
                    .frame(width: POSColumnLayout.orderWidth(for: proxy.size.width))
            }
        }
    }
}
