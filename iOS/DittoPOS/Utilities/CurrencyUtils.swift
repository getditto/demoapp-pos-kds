//
//  CurrencyUtils.swift
//  DittoPOS
//
//  Copyright © 2026 DittoLive Incorporated. All rights reserved.
//

import Foundation

// Whole-number minor units (cents for USD) avoids floating-point drift.
struct Price: Codable, Hashable, Equatable, Sendable {
    var amount: Int
    var currency: Currency

    init(cents: Int, currency: Currency = .usd) {
        self.amount = cents
        self.currency = currency
    }
}

enum Currency: String, Codable, Sendable {
    case chf
    case eur
    case gbp
    case usd
}

extension Price: CustomStringConvertible {
    static var formatter: NumberFormatter {
        let formatter = NumberFormatter()
        formatter.numberStyle = .currency
        formatter.maximumFractionDigits = 2
        return formatter
    }

    var description: String {
        let formatter = Self.formatter
        formatter.currencyCode = currency.rawValue
        return formatter.string(from: NSDecimalNumber(decimal: Decimal(amount) / 100))!
    }
}
