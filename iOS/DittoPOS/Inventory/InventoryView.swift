import AppUI
import Combine
import SwiftUI

private enum InventoryFormRoute: Identifiable {
    case create(ItemCreationModel)
    case edit(ItemEditModel)
    var id: DocumentID {
        switch self {
        case .create(let model): model.id

        case .edit(let model): model.id
        }
    }
    @MainActor var title: String {
        switch self {
        case .create: "New item"

        case .edit: "Edit item"
        }
    }
    @MainActor var isSubmitting: Bool {
        switch self {
        case .create(let model): model.isSubmitting

        case .edit(let model): model.isSubmitting
        }
    }
    @MainActor func cancel() {
        switch self {
        case .create(let model): model.cancel()

        case .edit(let model): model.cancel()
        }
    }
}

struct InventoryView: View {
    @StateObject private var inventory: InventoryModel
    private let repository: SaleItemsRepository
    private let locations: LocationsRepository
    let isActive: Bool
    let onPage: (AppPage?) -> Void
    @State private var form: InventoryFormRoute?
    @Environment(\.horizontalSizeClass) private var sizeClass

    init(
        repository: SaleItemsRepository, locations: LocationsRepository, isActive: Bool,
        onPage: @escaping (AppPage?) -> Void = { _ in }
    ) {
        self.repository = repository
        self.locations = locations
        self.isActive = isActive
        self.onPage = onPage
        _inventory = StateObject(
            wrappedValue: InventoryModel(
                repository: repository, locationPublisher: locations.$currentLocationId.eraseToAnyPublisher()))
    }
    var body: some View {
        Group {
            if let form, sizeClass != .regular {
                formContent(form, modal: false)
            } else {
                InventoryContent(inventory: inventory, onNewItem: beginCreation, onEdit: beginEditing) { item in
                    ProductPhotoView(reference: item.image, owner: item.documentId, store: repository.store)
                }
            }
        }
        .onAppear { updateVisibility() }
        .onChange(of: isActive) { _ in updateVisibility() }
        .onDisappear { inventory.setVisible(false) }
        .onChange(of: locations.currentLocationId) { _ in finishForm() }
        .onChange(of: sizeClass) { _ in
            updateVisibility()
            updatePage()
        }
        .sheet(
            item: Binding(
                get: { sizeClass == .regular ? form : nil },
                set: { if $0 == nil && sizeClass == .regular { finishForm() } })
        ) { form in
            VStack(alignment: .leading, spacing: AppLayout.gap) {
                Text(form.title).font(AppTypography.title).padding(.horizontal, AppLayout.padding)
                Text(locations.currentLocation?.name ?? "").font(AppTypography.footnote).foregroundStyle(
                    AppColors.secondaryText
                ).padding(.horizontal, AppLayout.padding)
                formContent(form, modal: true)
            }
            .padding(.top, AppLayout.padding).background(AppColors.background).presentationDetents([.large])
        }
    }

    @ViewBuilder private func formContent(_ route: InventoryFormRoute, modal: Bool) -> some View {
        let onCancel: (() -> Void)? = modal ? { cancelForm() } : nil
        switch route {
        case .create(let model): ItemCreationView(model: model, onFinish: finishForm, onCancel: onCancel)
        case .edit(let model):
            ItemEditView(model: model, photoStore: repository.store, onFinish: finishForm, onCancel: onCancel)
        }
    }

    private func beginCreation() {
        guard let id = locations.currentLocationId else { return }
        inventory.cancelEditing()
        form = .create(
            ItemCreationModel(
                locationId: id, currentLocation: { locations.currentLocationId }, create: repository.create))
        updateVisibility()
        updatePage()
    }

    private func beginEditing(_ item: SaleItem) {
        guard item.documentId.locationId == locations.currentLocationId else { return }
        inventory.cancelEditing()
        form = .edit(
            ItemEditModel(
                item: item, currentLocation: { locations.currentLocationId }, save: repository.edit,
                delete: repository.delete))
        updateVisibility()
        updatePage()
    }

    private func updateVisibility() { inventory.setVisible(isActive && (form == nil || sizeClass == .regular)) }
    private func updatePage() {
        guard let form, sizeClass != .regular else {
            onPage(nil)
            return
        }
        onPage(AppPage(title: form.title, backAction: cancelForm))
    }
    private func cancelForm() {
        guard let form, !form.isSubmitting else { return }
        form.cancel()
        finishForm()
    }
    private func finishForm() {
        form = nil
        onPage(nil)
        updateVisibility()
    }
}

struct InventoryContent<Photo: View>: View {
    @ObservedObject var inventory: InventoryModel
    var onNewItem: (() -> Void)? = nil
    var onEdit: ((SaleItem) -> Void)? = nil
    let photo: (SaleItem) -> Photo
    @State private var focusedItem: DocumentID?
    @Environment(\.horizontalSizeClass) private var sizeClass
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
                    List {
                        if inventory.state.edit == nil {
                            HStack {
                                Text(inventory.state.countLabel).font(AppTypography.footnote).foregroundStyle(
                                    AppColors.secondaryText)
                                Spacer()
                                if let onNewItem { Button("New item", action: onNewItem).buttonStyle(AppButtonStyle()) }
                            }.listRowSeparator(.hidden).listRowBackground(Color.clear)
                        }
                        ForEach(inventory.state.items, id: \.documentId) { item in
                            let row = InventoryRowViewModel(
                                item: item, activeEdit: inventory.state.edit, scaledDigitWidth: digitWidth)
                            VStack(alignment: .leading, spacing: AppLayout.gap) {
                                InventoryItemRow(
                                    viewModel: row, inventory: inventory, onFocus: { focusedItem = item.documentId },
                                    onEdit: sizeClass == .regular ? onEdit.map { edit in { edit(item) } } : nil
                                ) { photo(item) }
                                if let error = row.edit?.error {
                                    Text(error).font(AppTypography.caption).foregroundStyle(AppColors.critical)
                                        .accessibilityLabel("Error: \(error)")
                                }
                            }
                            .id(item.documentId)
                            .listRowSeparator(.hidden).listRowBackground(Color.clear).listRowInsets(
                                InventoryRowViewModel.listInsets
                            )
                            .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                                if let onEdit, row.canEdit, sizeClass != .regular {
                                    Button {
                                        onEdit(item)
                                    } label: {
                                        Label {
                                            Text("Edit")
                                        } icon: {
                                            AppIcon("pencil-simple")
                                        }
                                    }.tint(AppColors.brandText)
                                }
                            }
                        }
                    }
                    .listStyle(.plain).scrollContentBackground(.hidden).scrollDismissesKeyboard(.interactively)
                    .onChange(of: focusedItem) { id in
                        if let id { withAnimation { proxy.scrollTo(id, anchor: .center) } }
                    }
                }
            }
        }
        .background(AppColors.background)
        .onChange(of: inventory.state.edit?.id) { if $0 == nil { focusedItem = nil } }
    }
}
