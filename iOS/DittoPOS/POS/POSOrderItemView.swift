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
    var decrease: () -> Void = {}
    var increase: () -> Void = {}
    var remove: () -> Void = {}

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
                        quantityControls
                        Spacer()
                        Text(viewModel.total)
                    }
                    VStack(alignment: .leading, spacing: AppLayout.gap) {
                        quantityControls
                        Text(viewModel.total)
                    }
                }.font(AppTypography.body)
                if let shortage = viewModel.shortage { Text(shortage).font(AppTypography.caption).foregroundStyle(AppColors.critical) }
            }
        }
    }

    private var quantityControls: some View {
        HStack(spacing: AppLayout.gap) {
            AppCounter(canDecrement: viewModel.canEdit, canIncrement: viewModel.canIncrease, decrement: decrease, increment: increase) {
                Text(String(viewModel.line.qty)).font(AppTypography.quantity)
                    .frame(minWidth: AppLayout.controlHeight, minHeight: AppLayout.controlHeight)
                    .accessibilityLabel("\(viewModel.name) quantity")
            }
            Button(action: remove) { AppIcon("trash", size: AppLayout.secondaryIconSize) }
                .buttonStyle(AppButtonStyle(.text)).disabled(!viewModel.canEdit).accessibilityLabel("Remove \(viewModel.name)")
        }
    }

    private var photo: some View {
        OrderLinePhotoView(line: viewModel.line, orderID: viewModel.orderID, store: store)
            .frame(width: AppLayout.thumbnailSize, height: AppLayout.thumbnailSize)
    }
}
