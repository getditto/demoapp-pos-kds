import DittoAllToolsMenu
import DittoSwift
import AppUI
import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var manager: DittoManager
    @EnvironmentObject private var session: CartSession
    @EnvironmentObject private var ordersRepository: OrdersRepository
    @EnvironmentObject private var appearance: AppearanceSettings
    @EnvironmentObject private var locationsRepository: LocationsRepository
    @State private var showsLocations = false
    @State private var showsTools = false
    let onSelectLocation: (String) -> Void

    var body: some View {
        SettingsContent(location: locationsRepository.currentLocation?.name ?? "Location",
                        appearance: $appearance.selection,
                        version: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "",
                        build: Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "",
                        sdkVersion: Ditto.version,
                        onLocation: { showsLocations = true }, onTools: { showsTools = true })
            .navigationDestination(isPresented: $showsLocations) {
                LocationsView(locationsRepository: locationsRepository, ordersRepository: ordersRepository, session: session, onSelect: onSelectLocation)
            }
            .navigationDestination(isPresented: $showsTools) {
                AllToolsMenu(ditto: manager.ditto)
                    .toolbar(.visible, for: .navigationBar)
                    .navigationTitle("Ditto Tools")
            }
    }
}
