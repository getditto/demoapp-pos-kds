import Foundation

enum PhotoEdit: Sendable {
    case keep
    case remove
    case replace(PreparedPhoto)
}
