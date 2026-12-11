///
//  DittoPOSApp.swift
//  DittoPOS
//
//  Created by Eric Turner on 6/6/23.
//
//  Copyright © 2023 DittoLive Incorporated. All rights reserved.

import Combine
import SwiftUI

@main
struct DittoPOS: App {
    @State private var session: AppSession?
    @StateObject private var appearance = AppearanceSettings(defaults: Settings.defaults)

    var body: some Scene {
        WindowGroup {
            AppTheme(appearance: appearance) {
                if let session {
                    DemoAppContent(session: session)
                        .environmentObject(session.manager)
                } else {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .environmentObject(appearance)
            .task {
                let manager = await DittoManager.sharedInstanceInitializationTask.value
                if session == nil { session = AppSession(manager: manager) }
            }
        }
    }
}

private struct DemoAppContent: View {
    let session: AppSession

    var body: some View {
        MainView(locationsRepository: session.locationsRepository)
            .environmentObject(session.cartSession)
            .environmentObject(session.locationsRepository)
            .environmentObject(session.ordersRepository)
            .environmentObject(session.saleItemsRepository)
            .task {
                await DemoSeeder(store: session.manager.ditto.store).seedAll()
                try! await session.ordersRepository.runEvictionIfDue(selectedCartId: session.cartSession.selectedId)
            }
    }
}

@MainActor private final class AppSession {
    let manager: DittoManager
    let cartSession: CartSession
    let locationsRepository: LocationsRepository
    let ordersRepository: OrdersRepository
    let saleItemsRepository: SaleItemsRepository

    init(manager: DittoManager) {
        self.manager = manager
        let locationsRepository = LocationsRepository(ditto: manager.ditto, updateSyncGroup: { locationId in
            if let locationId { manager.applySyncGroup(locationId: locationId) }
            else { manager.resetSyncGroup() }
        })
        let ordersRepository = OrdersRepository(
            ditto: manager.ditto,
            locationPublisher: locationsRepository.$currentLocationId.eraseToAnyPublisher()
        )
        let saleItemsRepository = SaleItemsRepository(
            ditto: manager.ditto,
            locationPublisher: locationsRepository.$currentLocationId.eraseToAnyPublisher()
        )
        self.locationsRepository = locationsRepository
        cartSession = CartSession(repository: ordersRepository, defaults: Settings.defaults)
        self.ordersRepository = ordersRepository
        self.saleItemsRepository = saleItemsRepository
    }
}
