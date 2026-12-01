//
//  POSOrderTotalView.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import AppUI
import SwiftUI

struct POSOrderTotalView: View {
    @EnvironmentObject var viewModel: POSViewModel
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        VStack(spacing: AppLayout.mediumGap) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .bottom, spacing: AppLayout.gap) {
                    Text("Total")
                    Spacer()
                    amount
                }
                VStack(alignment: .leading, spacing: AppLayout.gap) {
                    Text("Total")
                    amount.frame(maxWidth: .infinity, alignment: .trailing)
                }
            }
            .font(AppTypography.body)
            .frame(minHeight: AppLayout.contentRowHeight)

            payButton
            clearButton
        }
    }

    private var amount: some View {
        Text(viewModel.presentation.total)
            .font(POSCheckoutLayout(sizeClass: sizeClass).totalFont)
    }

    private var clearButton: some View {
        Button(action: viewModel.clearCurrentOrderCart) {
            Text("Clear cart").frame(maxWidth: .infinity)
        }
        .buttonStyle(AppButtonStyle(.text))
        .disabled(viewModel.presentation.actionsDisabled)
    }

    private var payButton: some View {
        Button(action: viewModel.payCurrentOrder) {
            Text(viewModel.presentation.payAction).frame(maxWidth: .infinity)
        }
        .buttonStyle(AppButtonStyle())
        .disabled(viewModel.presentation.actionsDisabled)
    }
}
