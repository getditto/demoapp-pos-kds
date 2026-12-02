import Foundation

enum PhotoEdit: Sendable {
    case keep, remove, replace(PreparedPhoto)
}

