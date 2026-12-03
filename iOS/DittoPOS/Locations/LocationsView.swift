import AppUI
import SwiftUI

struct LocationsView: View {
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss
    @StateObject private var switching: LocationSwitchModel
    @StateObject private var viewModel: LocationsViewModel

    init(locationsRepository: LocationsRepository, ordersRepository: OrdersRepository, session: CartSession, onSelect: @escaping (String) -> Void) {
        _viewModel = StateObject(wrappedValue: LocationsViewModel(locationsRepository: locationsRepository))
        _switching = StateObject(wrappedValue: LocationSwitchModel(session: session, observe: ordersRepository.observeOrder, apply: ordersRepository.apply, activeLocation: { locationsRepository.currentLocationId }, activate: onSelect))
    }

    var body: some View {
        VStack(spacing: 0) {
            LocationHeader(title: "Select location", location: viewModel.selectedLocation?.name)
            if viewModel.isLoading {
                ProgressView("Loading locations…").frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if viewModel.locations.isEmpty {
                AppEmptyState("No locations available", message: "Demo locations will appear here.", icon: "map-pin")
            } else {
                ScrollView {
                    VStack(spacing: AppLayout.mediumGap) {
                        ForEach(viewModel.locations, id: \.id) { location in
                            Button {
                                switching.request(location)
                            } label: {
                                AppRow(location.name, icon: "map-pin", outlined: true) {
                                    if viewModel.selectedLocation?.id == location.id { AppIcon("check") }
                                    else { AppIcon("caret-right") }
                                }
                            }.buttonStyle(.plain).disabled(!switching.canSelect)
                        }
                    }.padding(AppLayout.padding)
                }
            }
        }
        .background(AppColors.background)
        .onAppear { switching.setVisible(scenePhase == .active) }
        .onChange(of: scenePhase) { switching.setVisible($0 == .active) }
        .onDisappear { switching.setVisible(false) }
        .onChange(of: switching.didSelect) { if $0 { dismiss() } }
        .alert("Switch to \(switching.destination?.name ?? "another location")?", isPresented: Binding(get: { switching.destination != nil }, set: { if !$0 { switching.destination = nil } }), presenting: switching.destination) { destination in
            Button("Stay here", role: .cancel) { switching.destination = nil }
            Button("Switch location", role: .destructive) { Task { try! await switching.confirm(destination) } }.disabled(!switching.canSelect)
        } message: { _ in
            Text("Your current cart will be canceled and its items returned to inventory at this location.")
        }
        .toolbar(.visible, for: .navigationBar)
        .navigationBarTitleDisplayMode(.inline)
    }
}
