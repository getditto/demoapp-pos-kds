//
//  POSOrderView.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import AppUI
import SwiftUI

struct POSOrderView: View {
    @EnvironmentObject var viewModel: POSViewModel

    var body: some View {
        VStack(alignment: .leading, spacing: AppLayout.mediumGap) {
            Text(viewModel.presentation.orderTitle).font(AppTypography.footnote).foregroundStyle(AppColors.secondaryText)
            if viewModel.orderItems.isEmpty {
                AppEmptyState("Your cart is empty", message: "Add items from the menu to start an order.", icon: "shopping-cart", style: .large)
            } else {
                ScrollView {
                    LazyVStack(spacing: AppLayout.mediumGap) {
                        ForEach(viewModel.orderItems, id: \.id) { entry in
                            if let row = viewModel.linePresentation(id: entry.id, line: entry.item) {
                                POSOrderItemView(viewModel: row, store: viewModel.photoStore,
                                                 decrease: { viewModel.decreaseLine(entry.id) },
                                                 increase: { viewModel.increaseLine(entry.id) },
                                                 remove: { viewModel.decreaseLine(entry.id, remove: true) })
                            }
                        }
                    }
                }
                .frame(maxHeight: .infinity)
            }
            POSOrderTotalView()
        }
        .padding(AppLayout.padding)
    }
}
