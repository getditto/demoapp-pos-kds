//
//  POSOrderItemView.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import AppUI
import DittoSwift
import SwiftUI

struct POSOrderItemView: View {
    let viewModel: POSOrderLineViewModel
    let store: DittoStore

    var body: some View {
        AppSurface(style: .outlined) {
            VStack(alignment: .leading, spacing: AppLayout.mediumGap) {
                HStack(spacing: AppLayout.gap) {
                    photo
                    VStack(alignment: .leading, spacing: AppLayout.smallGap) {
                        Text(viewModel.name).font(AppTypography.body.weight(.medium))
                        Text(viewModel.unitPrice).font(AppTypography.footnote).foregroundStyle(AppColors.secondaryText)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                ViewThatFits(in: .horizontal) {
                    HStack {
                        Text(viewModel.quantity)
                        Spacer()
                        Text(viewModel.total)
                    }
                    VStack(alignment: .leading, spacing: AppLayout.gap) {
                        Text(viewModel.quantity)
                        Text(viewModel.total)
                    }
                }.font(AppTypography.body)
            }
        }
    }

    private var photo: some View {
        OrderLinePhotoView(line: viewModel.line, orderID: viewModel.orderID, store: store)
            .frame(width: AppLayout.thumbnailSize, height: AppLayout.thumbnailSize)
    }
}
