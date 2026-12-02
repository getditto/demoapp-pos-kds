//
//  SaleItemView.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import AppUI
import DittoSwift
import SwiftUI

struct SaleItemView: View {
    let item: SaleItem
    let store: DittoStore
    let onAdd: () -> Void

    var body: some View {
        Button(action: onAdd) {
            VStack(alignment: .leading, spacing: 0) {
                ProductPhotoView(reference: item.image, owner: item.documentId, store: store, contentMode: .fill, cornerRadius: 0)
                    .frame(height: POSGridViewModel.imageHeight)
                    .clipped()
                VStack(alignment: .leading, spacing: AppLayout.smallGap) {
                    Text(item.name).font(AppTypography.body.weight(.medium))
                        .frame(maxWidth: .infinity, alignment: .leading)
                    HStack(spacing: AppLayout.gap) {
                        Text(item.price.description).font(AppTypography.footnote).foregroundStyle(AppColors.secondaryText)
                        Spacer(minLength: 0)
                        AppIcon("plus", size: AppLayout.secondaryIconSize)
                            .frame(width: AppLayout.controlHeight, height: AppLayout.controlHeight)
                            .foregroundStyle(AppColors.onAccent)
                            .background(AppColors.accent, in: RoundedRectangle(cornerRadius: AppLayout.buttonRadius))
                    }
                }.padding(AppLayout.mediumGap)
            }
            .background(AppColors.surface)
            .clipShape(RoundedRectangle(cornerRadius: AppLayout.radius))
            .overlay(RoundedRectangle(cornerRadius: AppLayout.radius).strokeBorder(AppColors.subtleBorder))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Add \(item.name), \(item.price.description)")
    }
}
