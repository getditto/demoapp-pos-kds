///
//  POSView.swift
//  DittoPOS
//
//  Created by Eric Turner on 6/15/23.
//
//  Copyright © 2023 DittoLive Incorporated. All rights reserved.

import AppUI
import Combine
import SwiftUI

struct POSView: View {
    @StateObject private var viewModel: POSViewModel
    let isActive: Bool
    @Binding var showingCart: Bool

    init(
        ordersRepository: OrdersRepository,
        saleItemsRepository: SaleItemsRepository,
        locationsRepository: LocationsRepository,
        session: CartSession,
        isActive: Bool = true,
        showingCart: Binding<Bool> = .constant(false)
    ) {
        _viewModel = StateObject(wrappedValue: POSViewModel(
            ordersRepository: ordersRepository,
            saleItemsRepository: saleItemsRepository, session: session,
            locationPublisher: locationsRepository.$currentLocationId.eraseToAnyPublisher(),
            locationId: { locationsRepository.currentLocationId }
        ))
        self.isActive = isActive
        _showingCart = showingCart
    }

    var body: some View {
        POSContent(showingCart: $showingCart)
            .environmentObject(viewModel)
            .onAppear { viewModel.setVisible(isActive) }
            .onChange(of: isActive) { viewModel.setVisible($0) }
            .onDisappear { viewModel.setVisible(false) }
    }
}

struct POSContent: View {
    @EnvironmentObject var viewModel: POSViewModel
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Binding var showingCart: Bool

    var body: some View {
        Group {
            if viewModel.isLoading {
                ProgressView()
            } else {
                if sizeClass == .regular {
                    POSSplitLayout {
                        POSGridView()
                    } order: {
                        AppSurface(contentPadding: .init()) { POSOrderView() }
                    }
                    .padding(.horizontal, AppLayout.padding)
                    .padding(.bottom, AppLayout.padding)
                } else if showingCart {
                    POSOrderView()
                } else {
                    VStack(spacing: AppLayout.mediumGap) {
                        POSGridView()
                        Button { showingCart = true } label: {
                            Text(viewModel.presentation.cartAction).frame(maxWidth: .infinity)
                        }
                        .buttonStyle(AppButtonStyle())
                        .disabled(!viewModel.presentation.canOpenCart)
                        .accessibilityIdentifier("view-cart")
                    }
                    .padding(AppLayout.padding)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(AppColors.background)
    }
}
