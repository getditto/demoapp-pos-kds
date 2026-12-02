import AppUI
import DittoSwift
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

struct ItemPhotoInput: View {
    @Binding var draft: ItemPhotoDraft
    var store: DittoStore? = nil
    var owner: DocumentID? = nil
    @State private var sourceMenu = false
    @State private var library = false
    @State private var files = false
    @State private var camera = false
    @State private var selectedPhoto: PhotosPickerItem?
    @State private var candidate: PhotoCandidate?
    @State private var pendingCameraData: Data?
    @State private var error: String?

    private var preview: Image? {
        guard let photo = draft.selected, let image = UIImage(data: photo.data) else { return nil }
        return Image(uiImage: image)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: AppLayout.gap) {
            AppSurface(style: .outlined) {
                HStack(spacing: AppLayout.mediumGap) {
                    Group {
                        if let reference = draft.reference, let store, let owner {
                            ProductPhotoView(reference: reference, owner: owner, store: store)
                        } else {
                            AppPhoto(image: preview)
                        }
                    }.frame(width: AppLayout.emptyIconSize, height: AppLayout.emptyIconSize)
                    VStack(alignment: .leading, spacing: AppLayout.smallGap) {
                        Text("Photo (optional)").font(AppTypography.caption).foregroundStyle(AppColors.secondaryText)
                        if !draft.hasPhoto { Text("No photo").font(AppTypography.footnote) }
                    }
                    Spacer(minLength: AppLayout.gap)
                    Button {
                        sourceMenu = true
                    } label: {
                        AppIcon(!draft.hasPhoto ? "plus" : "pencil-simple", size: AppLayout.secondaryIconSize)
                    }
                    .buttonStyle(AppButtonStyle(.text)).accessibilityLabel(
                        !draft.hasPhoto ? "Add photo" : "Change photo")
                    if draft.hasPhoto {
                        Button {
                            draft.remove()
                        } label: {
                            AppIcon("trash", size: AppLayout.secondaryIconSize)
                        }
                        .buttonStyle(AppButtonStyle(.text)).accessibilityLabel("Remove photo")
                    }
                }
            }
            if let error { Text(error).font(AppTypography.footnote).foregroundStyle(AppColors.critical) }
        }
        .confirmationDialog("Add photo", isPresented: $sourceMenu, titleVisibility: .visible) {
            Button("Take photo") {
                if UIImagePickerController.isSourceTypeAvailable(.camera) {
                    camera = true
                } else {
                    error = "Camera is unavailable. Choose a photo or browse files instead."
                }
            }
            Button("Choose photo") { library = true }
            Button("Browse files") { files = true }
        }
        .photosPicker(isPresented: $library, selection: $selectedPhoto, matching: .images)
        .task(id: selectedPhoto) {
            guard let selection = selectedPhoto else { return }
            do {
                guard let data = try await selection.loadTransferable(type: Data.self) else {
                    throw PhotoPreparation.Failure.unreadableImage
                }
                guard !Task.isCancelled else { return }
                try choose(data)
            } catch {
                if !Task.isCancelled { showPhotoOpenError() }
            }
            selectedPhoto = nil
        }
        .fileImporter(isPresented: $files, allowedContentTypes: [.image]) { result in
            do {
                let url = try result.get()
                let access = url.startAccessingSecurityScopedResource()
                defer { if access { url.stopAccessingSecurityScopedResource() } }
                try choose(Data(contentsOf: url))
            } catch {
                if (error as NSError).code != NSUserCancelledError { showPhotoOpenError() }
            }
        }
        .sheet(
            isPresented: $camera,
            onDismiss: {
                if let data = pendingCameraData {
                    pendingCameraData = nil
                    do { try choose(data) } catch { showPhotoOpenError() }
                }
            }
        ) {
            CameraPhotoCapture { data in
                pendingCameraData = data
                camera = false
            }
        }
        .sheet(item: $candidate) { candidate in
            PhotoCropView(
                candidate: candidate,
                onUse: {
                    draft.select($0)
                    self.candidate = nil
                }, onCancel: { self.candidate = nil })
        }
    }

    private func showPhotoOpenError() {
        error = "This photo could not be opened. Choose another image."
    }

    private func choose(_ data: Data) throws {
        candidate = try PhotoCandidate(data: data)
        error = nil
    }
}

private struct CameraPhotoCapture: UIViewControllerRepresentable {
    let onComplete: (Data?) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(onComplete: onComplete) }
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.mediaTypes = [UTType.image.identifier]
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ controller: UIImagePickerController, context: Context) {}

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let onComplete: (Data?) -> Void
        init(onComplete: @escaping (Data?) -> Void) { self.onComplete = onComplete }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { onComplete(nil) }
        func imagePickerController(
            _ picker: UIImagePickerController,
            didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
        ) {
            onComplete((info[.originalImage] as? UIImage)?.jpegData(compressionQuality: 1))
        }
    }
}
