//
//  DittoExtensions.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import Combine
import DittoSwift
import Foundation

// MARK: - JSON encoding / decoding

// Shared UTC precision keeps stored dates chronologically sortable across platforms.
enum DittoWireDate {
    private static let readers: [DateFormatter] = [
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXXXX"
    ].map { format in
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.dateFormat = format
        return formatter
    }

    static func string(from date: Date) -> String {
        let milliseconds = (date.timeIntervalSince1970 * 1000).rounded(.down)
        return readers[0].string(from: Date(timeIntervalSince1970: milliseconds / 1000))
    }

    static func date(from string: String) throws -> Date {
        guard let date = readers.lazy.compactMap({ $0.date(from: string) }).first else {
            throw DecodingError.dataCorrupted(
                .init(codingPath: [], debugDescription: "invalid ISO 8601 date: \(string)")
            )
        }
        return date
    }
}

extension JSONEncoder {
    static var ditto: JSONEncoder {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .custom { date, encoder in
            var container = encoder.singleValueContainer()
            try container.encode(DittoWireDate.string(from: date))
        }
        return encoder
    }
}

extension JSONDecoder {
    static var ditto: JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let raw = try decoder.singleValueContainer().decode(String.self)
            return try DittoWireDate.date(from: raw)
        }
        return decoder
    }
}

extension Encodable {
    func dittoJSONString() throws -> String {
        let data = try JSONEncoder.ditto.encode(self)
        return String(decoding: data, as: UTF8.self)
    }
}

extension DittoQueryResultItem {
    func decode<T: Decodable>(decoder: JSONDecoder = .ditto) throws -> T {
        defer { dematerialize() }
        return try decoder.decode(T.self, from: jsonData())
    }
}

extension DittoQueryResult {
    func decode<T: Decodable>(decoder: JSONDecoder = .ditto) throws -> [T] {
        try items.map { try $0.decode(decoder: decoder) }
    }

    // One incomplete document must not hide the rest of the observed catalog/orders.
    func decodeOrSkip<T: Decodable>(decoder: JSONDecoder = .ditto) -> [T] {
        items.compactMap { try? $0.decode(decoder: decoder) }
    }
}

// MARK: - Combine wrappers

private let observerDecodingQueue = DispatchQueue(label: "live.ditto.pos.observer-decoding", qos: .userInitiated)

// Combine subjects lack Sendable; this bridge confines sends to the main actor.
private final class ObserverSubject<Output: Sendable>: @unchecked Sendable {
    let subject = CurrentValueSubject<Output?, Never>(nil)
}

extension DittoStore {
    // https://docs.ditto.live/sdk/latest/crud/observing-data-changes
    func observePublisher<T: Decodable & Sendable>(
        query: String,
        arguments: [String: Any?]? = nil,
        mapTo: T.Type
    ) -> AnyPublisher<[T], Never> {
        Deferred { () -> AnyPublisher<[T], Never> in
            let subject = ObserverSubject<[T]>()
            let observer = try! self.registerObserver(
                query: query,
                arguments: arguments,
                deliverOn: observerDecodingQueue,
                handlerWithSignalNext: { result, signalNext in
                    let decodedItems: [T] = result.decodeOrSkip()
                    // Hold the signal through UI delivery so Ditto can coalesce intervening changes.
                    Task { @MainActor in
                        defer { signalNext() }
                        subject.subject.send(decodedItems)
                    }
                }
            )
            return subject.subject.compactMap { $0 }
                .handleEvents(receiveCancel: { observer.cancel() })
                .eraseToAnyPublisher()
        }
        .eraseToAnyPublisher()
    }
}
