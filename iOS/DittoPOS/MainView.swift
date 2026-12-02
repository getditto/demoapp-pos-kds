import SwiftUI

struct MainView: View {
    @Environment(\.scenePhase) private var scenePhase
    @EnvironmentObject var cartSession: CartSession
    @EnvironmentObject var ordersRepository: OrdersRepository
    @EnvironmentObject var saleItemsRepository: SaleItemsRepository
    @EnvironmentObject var locationsRepository: LocationsRepository
    @StateObject private var viewModel: MainViewModel
    @State private var showingCart = false
    @State private var inventoryPage: AppPage?
    @Environment(\.horizontalSizeClass) private var sizeClass

    init(locationsRepository: LocationsRepository) {
        _viewModel = StateObject(wrappedValue: MainViewModel(locationsRepository: locationsRepository))
    }

    var body: some View {
        AppShell(selectedTab: $viewModel.selectedTab, needsLocation: viewModel.needsLocation,
            location: locationsRepository.currentLocation?.name, pages: pages
        ) {
            POSView(ordersRepository: ordersRepository, saleItemsRepository: saleItemsRepository,
                    locationsRepository: locationsRepository, session: cartSession,
                    isActive: scenePhase == .active && viewModel.selectedTab == .pos, showingCart: $showingCart)
        } kds: {
            KDSView(ordersRepository: ordersRepository,
                    isActive: scenePhase == .active && viewModel.selectedTab == .kds)
        } orders: {
            OrdersView(repository: ordersRepository,
                       isActive: scenePhase == .active && viewModel.selectedTab == .orders)
        } inventory: {
            InventoryView(repository: saleItemsRepository, locations: locationsRepository,
                isActive: scenePhase == .active && viewModel.selectedTab == .inventory, onPage: { inventoryPage = $0 })
        } settings: {
            SettingsView(onSelectLocation: viewModel.selectLocation)
        } locations: {
            LocationsView(locationsRepository: locationsRepository, ordersRepository: ordersRepository, session: cartSession, onSelect: viewModel.selectLocation)
        }
        .onAppear { locationsRepository.setVisible(scenePhase == .active) }
        .onChange(of: scenePhase) { locationsRepository.setVisible($0 == .active) }
        .onDisappear { locationsRepository.setVisible(false) }
    }

    private var pages: [TabViews: AppPage] {
        var pages: [TabViews: AppPage] = [:]
        if showingCart && sizeClass != .regular {
            pages[.pos] = AppPage(title: "Cart", backAction: { showingCart = false })
        }
        pages[.inventory] = inventoryPage
        return pages
    }
}
