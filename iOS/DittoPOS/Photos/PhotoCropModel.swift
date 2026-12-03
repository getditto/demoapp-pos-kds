import CoreGraphics
import Foundation

struct PhotoCropModel {
    let width: Double
    let height: Double
    private(set) var crop = SquarePhotoCrop()
    static let maximumZoom = 8.0
    static let zoomStep = 1.25

    var zoomLabel: String { "Zoom \(Int((crop.zoom * 100).rounded()))%" }
    var canZoomOut: Bool { crop.zoom > 1 }
    var canZoomIn: Bool { crop.zoom < Self.maximumZoom }

    mutating func reset() { crop = SquarePhotoCrop() }

    mutating func adjust(panX: Double = 0, panY: Double = 0, viewport: Double, zoom: Double = 1) {
        guard width > 0, height > 0, viewport > 0, panX.isFinite, panY.isFinite, zoom.isFinite, zoom > 0 else { return }
        let sourceSide = min(width, height) / crop.zoom
        let newZoom = min(Self.maximumZoom, max(1, crop.zoom * zoom))
        let halfSide = min(width, height) / newZoom / 2
        let centerX = crop.centerX * width - panX / viewport * sourceSide
        let centerY = crop.centerY * height - panY / viewport * sourceSide
        crop = SquarePhotoCrop(
            centerX: min(width - halfSide, max(halfSide, centerX)) / width,
            centerY: min(height - halfSide, max(halfSide, centerY)) / height,
            zoom: newZoom
        )
    }

    func imageSize(in side: CGFloat) -> CGSize {
        let scale = Double(side) / min(width, height) * crop.zoom
        return CGSize(width: width * scale, height: height * scale)
    }

    func imageOffset(in side: CGFloat) -> CGSize {
        let size = imageSize(in: side)
        return CGSize(
            width: (0.5 - crop.centerX) * Double(size.width), height: (0.5 - crop.centerY) * Double(size.height))
    }
}