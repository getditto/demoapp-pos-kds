import Foundation

struct ItemPhotoDraft {
    var original: PhotoReference?
    var selected: PreparedPhoto?
    var isRemoved = false
    var reference: PhotoReference? { isRemoved || selected != nil ? nil : original }
    var hasPhoto: Bool { selected != nil || reference != nil }
    var edit: PhotoEdit {
        if let selected { return .replace(selected) }
        return isRemoved ? .remove : .keep
    }
    mutating func select(_ photo: PreparedPhoto) {
        selected = photo
        isRemoved = false
    }
    mutating func remove() {
        selected = nil
        isRemoved = true
    }
}
