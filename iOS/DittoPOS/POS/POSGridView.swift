//
//  POSGridView.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import AppUI
import SwiftUI

struct POSGridView: View {
    @EnvironmentObject var viewModel: POSViewModel
    @ScaledMetric(relativeTo: .body) private var minimumCardWidth = POSGridViewModel.minimumCardWidth

    var body: some View {
        let layout = POSGridViewModel(scaledMinimumWidth: minimumCardWidth)
        VStack(alignment: .leading, spacing: AppLayout.mediumGap) {
            HStack {
                Text("Menu").font(AppTypography.heading).accessibilityAddTraits(.isHeader)
                Spacer()
                Text(viewModel.presentation.itemCount).font(AppTypography.caption).foregroundStyle(AppColors.secondaryText)
            }
            if viewModel.saleItems.isEmpty {
                AppEmptyState("No items yet", message: "Items for this location will appear here.", icon: "package", style: .large)
            } else {
                ScrollView {
                    LazyVGrid(columns: layout.columns, spacing: AppLayout.mediumGap) {
                        ForEach(viewModel.saleItems, id: \.documentId) { item in
                            SaleItemView(item: item, store: viewModel.photoStore, enabled: viewModel.canAdd(item.documentId)) {
                                viewModel.addOrderItem(item)
                            }
                        }
                    }
                }
            }
        }
    }
}
