import AppUI
import SwiftUI

struct AppPage {
    let title: String
    let backAction: () -> Void
}

struct AppShell<POS: View, KDS: View, OrdersPage: View, InventoryPage: View, SettingsPage: View, Locations: View>: View {
    @Binding var selectedTab: TabViews
    let needsLocation: Bool
    let location: String?
    let pages: [TabViews: AppPage]
    private let pos: POS
    private let kds: KDS
    private let orders: OrdersPage
    private let inventory: InventoryPage
    private let settings: SettingsPage
    private let locations: Locations

    init(
        selectedTab: Binding<TabViews>, needsLocation: Bool, location: String?, pages: [TabViews: AppPage] = [:],
        @ViewBuilder pos: () -> POS, @ViewBuilder kds: () -> KDS,
         @ViewBuilder orders: () -> OrdersPage, @ViewBuilder inventory: () -> InventoryPage,
         @ViewBuilder settings: () -> SettingsPage, @ViewBuilder locations: () -> Locations) {
        _selectedTab = selectedTab
        self.needsLocation = needsLocation
        self.location = location
        self.pages = pages
        self.pos = pos(); self.kds = kds(); self.orders = orders(); self.inventory = inventory(); self.settings = settings(); self.locations = locations()
    }

    var body: some View {
        NavigationStack {
            Group {
                if needsLocation {
                    locations
                } else {
                    VStack(spacing: 0) {
                        LocationHeader(
                            title: pages[selectedTab]?.title ?? title, location: location,
                            backAction: pages[selectedTab]?.backAction)
                        TabView(selection: $selectedTab) {
                            pos.tabItem { Label { Text("POS") } icon: { AppIcon("cash-register") } }.tag(TabViews.pos)
                            kds.tabItem { Label { Text("KDS") } icon: { AppIcon("cooking-pot") } }.tag(TabViews.kds)
                            orders.tabItem { Label { Text("Orders") } icon: { AppIcon("receipt") } }.tag(TabViews.orders)
                            inventory.tabItem { Label { Text("Inventory") } icon: { AppIcon("package") } }.tag(TabViews.inventory)
                            settings.tabItem { Label { Text("Settings") } icon: { AppIcon("gear") } }.tag(TabViews.settings)
                        }
                        .toolbarBackground(AppColors.surface, for: .tabBar)
                        .toolbarBackground(.visible, for: .tabBar)
                    }
                }
            }
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    private var title: String {
        switch selectedTab {
        case .pos: return "Point of sale"
        case .kds: return "Kitchen display"
        case .orders: return "Orders"
        case .inventory: return "Inventory"
        case .settings: return "Settings"
        }
    }
}

struct LocationHeader: View {
    let title: String
    let location: String?
    var backAction: (() -> Void)? = nil
    var body: some View {
        AppHeader(title, backAction: backAction) {
            if let location, !location.isEmpty {
                HStack(spacing: AppLayout.accessoryGap) {
                    AppIcon("map-pin", size: AppLayout.secondaryIconSize)
                    Text(location).font(AppTypography.footnote)
                }.foregroundStyle(AppColors.secondaryText)
            }
        }
    }
}
