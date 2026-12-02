import AppUI
import Combine
import SwiftUI

struct InventoryView: View {
    @StateObject private var inventory: InventoryModel
    private let repository: SaleItemsRepository
    private let locations: LocationsRepository
    let isActive: Bool
    let onPage: (AppPage?) -> Void
    @State private var creation: ItemCreationModel?
    @Environment(\.horizontalSizeClass) private var sizeClass

    init(
        repository: SaleItemsRepository, locations: LocationsRepository, isActive: Bool,
        onPage: @escaping (AppPage?) -> Void = { _ in }
    ) {
        self.repository = repository
        self.locations = locations
        self.isActive = isActive
        self.onPage = onPage
        _inventory = StateObject(wrappedValue: InventoryModel(repository: repository, locationPublisher: locations.$currentLocationId.eraseToAnyPublisher()))
    }
    var body: some View {
        Group {
            if let creation, sizeClass != .regular {
                ItemCreationView(model: creation, onFinish: finishCreation)
            } else {
                InventoryContent(inventory: inventory, onNewItem: beginCreation) { item in
                    ProductPhotoView(reference: item.image, owner: item.documentId, store: repository.store)
                }
            }
        }
        .onAppear { inventory.setVisible(isActive && (creation == nil || sizeClass == .regular)) }
        .onChange(of: isActive) { inventory.setVisible($0 && (creation == nil || sizeClass == .regular)) }
        .onDisappear { inventory.setVisible(false) }
        .onChange(of: locations.currentLocationId) { _ in finishCreation() }
        .onChange(of: sizeClass) { _ in
            inventory.setVisible(isActive && (creation == nil || sizeClass == .regular))
            updatePage()
        }
        .sheet(
            item: Binding(
                get: { sizeClass == .regular ? creation : nil },
                set: { if $0 == nil && sizeClass == .regular { finishCreation() } })
        ) { model in
            VStack(alignment: .leading, spacing: AppLayout.gap) {
                Text("New item").font(AppTypography.title).padding(.horizontal, AppLayout.padding)
                Text(locations.currentLocation?.name ?? "").font(AppTypography.footnote).foregroundStyle(
                    AppColors.secondaryText
                ).padding(.horizontal, AppLayout.padding)
                ItemCreationView(
                    model: model, onFinish: finishCreation,
                    onCancel: {
                        model.cancel()
                        finishCreation()
                    })
            }
            .padding(.top, AppLayout.padding)
            .background(AppColors.background)
            .presentationDetents([.medium, .large])
            .interactiveDismissDisabled(model.isSubmitting)
        }
    }

    private func beginCreation() {
        guard let id = locations.currentLocationId else { return }
        inventory.cancelEditing()
        let model = ItemCreationModel(
            locationId: id, currentLocation: { locations.currentLocationId }, create: repository.create)
        creation = model
        inventory.setVisible(isActive && sizeClass == .regular)
        updatePage()
    }

    private func updatePage() {
        guard let model = creation, sizeClass != .regular else { onPage(nil); return }
        onPage(
            AppPage(
                title: "New item",
                backAction: {
                    guard !model.isSubmitting else { return }
                    model.cancel()
                    finishCreation()
                }))
    }

    private func finishCreation() {
        creation = nil
        onPage(nil)
        inventory.setVisible(isActive)
    }
}

struct InventoryContent<Photo: View>: View {
    @ObservedObject var inventory: InventoryModel
    var onNewItem: (() -> Void)? = nil
    let photo: (SaleItem) -> Photo
    @State private var focusedItem: DocumentID?
    @ScaledMetric(relativeTo: .body) private var digitWidth = InventoryRowViewModel.digitWidth

    var body: some View {
        Group {
            if inventory.state.isLoading {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if inventory.state.items.isEmpty {
                VStack {
                    AppEmptyState(
                        "No items yet", message: "Create an item to start inventory at this location.", icon: "package",
                        style: .large)
                    if let onNewItem {
                        Button("New item", action: onNewItem).buttonStyle(AppButtonStyle()).padding(AppLayout.padding)
                    }
                }
            } else {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: AppLayout.mediumGap) {
                            if inventory.state.edit == nil {
                                HStack {
                                    Text("\(inventory.state.items.count) items").font(AppTypography.footnote)
                                        .foregroundStyle(AppColors.secondaryText)
                                    Spacer()
                                    if let onNewItem {
                                        Button("New item", action: onNewItem).buttonStyle(AppButtonStyle())
                                    }
                                }.padding(.bottom, AppLayout.smallGap)
                            }
                            ForEach(inventory.state.items, id: \.documentId) { item in
                                let row = InventoryRowViewModel(item: item, activeEdit: inventory.state.edit, scaledDigitWidth: digitWidth)
                                VStack(alignment: .leading, spacing: AppLayout.gap) {
                                    InventoryItemRow(viewModel: row, inventory: inventory, onFocus: { focusedItem = item.documentId }) { photo(item) }
                                    if let error = row.edit?.error {
                                        Text(error).font(AppTypography.caption).foregroundStyle(AppColors.critical)
                                            .accessibilityLabel("Error: \(error)")
                                    }
                                }.id(item.documentId)
                            }
                        }.padding(AppLayout.padding)
                    }
                    .scrollDismissesKeyboard(.interactively)
                    .onChange(of: focusedItem) { id in
                        if let id { withAnimation { proxy.scrollTo(id, anchor: .center) } }
                    }
                }
            }
        }
        .background(AppColors.background)
        .onChange(of: inventory.state.edit?.id) { id in if id == nil { focusedItem = nil } }
    }
}
