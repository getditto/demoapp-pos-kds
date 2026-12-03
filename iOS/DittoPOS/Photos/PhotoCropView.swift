import AppUI
import SwiftUI

struct PhotoCandidate: Identifiable {
    let id = UUID()
    let data: Data
    let preview: UIImage

    init(data: Data) throws {
        self.data = data
        preview = UIImage(cgImage: try PhotoPreparation.preview(data))
    }
}

struct PhotoCropView: View {
    let candidate: PhotoCandidate
    let onUse: (PreparedPhoto) -> Void
    let onCancel: () -> Void
    @State private var model: PhotoCropModel
    @State private var previousDrag = CGSize.zero
    @State private var previousMagnification: CGFloat = 1
    @State private var isPreparing = false
    @State private var error: String?

    init(candidate: PhotoCandidate, onUse: @escaping (PreparedPhoto) -> Void, onCancel: @escaping () -> Void) {
        self.candidate = candidate
        self.onUse = onUse
        self.onCancel = onCancel
        _model = State(
            initialValue: PhotoCropModel(
                width: Double(candidate.preview.size.width), height: Double(candidate.preview.size.height)))
    }

    var body: some View {
        BrandTheme {
            VStack(alignment: .leading, spacing: AppLayout.padding) {
                Text("Crop photo").font(AppTypography.title)
                Text("Drag to reposition. Pinch to zoom.").foregroundStyle(AppColors.secondaryText)
                GeometryReader { proxy in
                    let side = min(proxy.size.width, proxy.size.height)
                    let size = model.imageSize(in: side)
                    let offset = model.imageOffset(in: side)
                    ZStack {
                        AppColors.surface
                        Image(uiImage: candidate.preview).resizable()
                            .frame(width: size.width, height: size.height)
                            .offset(x: offset.width, y: offset.height)
                    }
                    .frame(width: side, height: side)
                    .clipped()
                    .contentShape(Rectangle())
                    .gesture(
                        DragGesture().onChanged { value in
                            model.adjust(
                                panX: value.translation.width - previousDrag.width,
                                panY: value.translation.height - previousDrag.height, viewport: side)
                            previousDrag = value.translation
                        }.onEnded { _ in previousDrag = .zero }
                    )
                    .simultaneousGesture(
                        MagnificationGesture().onChanged { value in
                            model.adjust(viewport: side, zoom: value / previousMagnification)
                            previousMagnification = value
                        }.onEnded { _ in previousMagnification = 1 }
                    )
                    .accessibilityLabel("Square photo crop")
                    .accessibilityHint("Use the zoom buttons to adjust the crop.")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }.frame(maxHeight: .infinity)
                HStack {
                    zoomButton("minus", enabled: model.canZoomOut, factor: 1 / PhotoCropModel.zoomStep)
                    Text(model.zoomLabel).font(AppTypography.footnote).frame(maxWidth: .infinity, alignment: .leading)
                    zoomButton("plus", enabled: model.canZoomIn, factor: PhotoCropModel.zoomStep)
                }
                Button("Reset crop") { model.reset() }.buttonStyle(AppButtonStyle(.text)).frame(maxWidth: .infinity)
                if let error { Text(error).font(AppTypography.footnote).foregroundStyle(AppColors.critical) }
                Text("Square photo").font(AppTypography.footnote).foregroundStyle(AppColors.secondaryText)
                Button(action: usePhoto) { Text("Use photo").frame(maxWidth: .infinity) }
                    .buttonStyle(AppButtonStyle()).disabled(isPreparing)
                Button(action: onCancel) { Text("Cancel").frame(maxWidth: .infinity) }
                    .buttonStyle(AppButtonStyle(.secondary)).disabled(isPreparing)
            }.padding(AppLayout.padding)
        }
        .interactiveDismissDisabled(isPreparing)
    }

    private func zoomButton(_ icon: String, enabled: Bool, factor: Double) -> some View {
        Button {
            model.adjust(viewport: 1, zoom: factor)
        } label: {
            AppIcon(icon, size: AppLayout.secondaryIconSize)
        }
        .buttonStyle(AppButtonStyle(.secondary)).disabled(!enabled || isPreparing)
        .accessibilityLabel(icon == "plus" ? "Zoom in" : "Zoom out")
    }

    private func usePhoto() {
        guard !isPreparing else { return }
        isPreparing = true
        let crop = model.crop
        let data = candidate.data
        Task {
            do {
                let result = try await Task.detached { try PhotoPreparation.prepare(data, crop: crop) }.value
                onUse(result)
            } catch {
                self.error = "This photo could not be prepared. Try another crop or image."
            }
            isPreparing = false
        }
    }
}