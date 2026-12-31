import Foundation

/** Erkennt an erkanntem Text, ob ein Foto ein Beleg, Brief oder sonstiges Dokument ist (wie in der Android-App). */
public enum Belege {
    private static let stichworte: [NSRegularExpression] = [
        "rechnung", "rechnungsnummer", "quittung", "kassenbon", "beleg", "bon", "summe", "zwischensumme", "gesamt",
        "gesamtbetrag", "betrag", "mwst", "ust", "netto", "brutto", "steuer", "steuernummer", "iban", "bic",
        "kundennummer", "vertragsnummer", "zahlung", "zahlbetrag", "kartenzahlung", "bar", "rückgeld", "total",
        "invoice", "receipt", "vertrag", "bescheid", "versicherung", "mahnung", "kündigung", "anschrift",
        "sehr geehrte", "sehr geehrter", "mit freundlichen grüßen", "unterschrift", "datum", "seite",
    ].map { try! NSRegularExpression(pattern: "(?<![\\p{L}])" + NSRegularExpression.escapedPattern(for: $0) + "(?![\\p{L}])") }

    private static let wort = try! NSRegularExpression(pattern: "\\p{L}{2,}")
    private static let preis = try! NSRegularExpression(pattern: "\\d+[.,]\\d{2}(?!\\d)")

    private static func zaehle(_ r: NSRegularExpression, _ t: String) -> Int {
        r.numberOfMatches(in: t, range: NSRange(t.startIndex..., in: t))
    }

    public static func istDokument(_ text: String) -> Bool {
        let t = text.lowercased()
        let woerter = zaehle(wort, t)
        let treffer = stichworte.filter { zaehle($0, t) > 0 }.count + (t.contains("€") ? 1 : 0)
        let preise = zaehle(preis, t)
        return (treffer >= 2 && woerter >= 12) || (preise >= 3 && woerter >= 8) || woerter >= 90
    }

    /** Fotos, die die Texterkennung noch prüfen soll: mindestens einen Tag alt, noch nicht geprüft, neueste zuerst. */
    public static func kandidaten(_ medien: [Medium], geprueft: Set<String>, jetzt: Date, schutz: Schutz = Schutz()) -> [Medium] {
        medien.filter {
            $0.art == .foto && !geprueft.contains($0.id) && !schutz.deckt($0) && $0.erstellt < jetzt.addingTimeInterval(-Regeln.tag)
                && !$0.alben.contains(Alben.papierkorb)
        }.sorted { $0.erstellt > $1.erstellt }
    }
}

/** Sortierungen: Sie legen Einträge nur in Alben der Mediathek – nichts wird verschoben oder gelöscht. */
public enum Sortierung: String, Codable, Sendable, CaseIterable, Identifiable {
    case screenshotsNachMonat, belege

    public var id: String { rawValue }

    public var titel: String {
        switch self {
        case .screenshotsNachMonat: return "Screenshots nach Monat"
        case .belege: return "Belege und Dokumente"
        }
    }

    public var beschreibung: String {
        switch self {
        case .screenshotsNachMonat:
            return "Screenshots aus früheren Monaten kommen in Alben wie „Screenshots 2026-10“; der laufende Monat bleibt."
        case .belege:
            return "Die Texterkennung des iPhones prüft Fotos auf dem Gerät. Rechnungen, Kassenbons und Briefe kommen ins Album „Dokumente“."
        }
    }
}

/** Ein Album und was neu hinein soll. */
public struct Einsortieren: Equatable, Sendable {
    public let album: String
    public let ids: [String]

    public init(album: String, ids: [String]) {
        self.album = album
        self.ids = ids
    }
}

public enum Sortieren {
    /** Screenshots aus früheren Monaten, die noch nicht im Album ihres Monats liegen. */
    public static func screenshots(_ medien: [Medium], jetzt: Date, schutz: Schutz = Schutz(), kalender: Calendar = .current) -> [Einsortieren] {
        let laufend = Alben.screenshots(jetzt, kalender: kalender)
        var plan: [String: [String]] = [:]
        for m in medien where m.art == .screenshot && !schutz.deckt(m) && !m.alben.contains(Alben.papierkorb) {
            let album = Alben.screenshots(m.erstellt, kalender: kalender)
            if album < laufend && !m.alben.contains(album) { plan[album, default: []].append(m.id) }
        }
        return plan.keys.sorted().map { Einsortieren(album: $0, ids: plan[$0]!.sorted()) }
    }

    /** Als Dokument erkannte Fotos, die noch nicht im Album „Dokumente“ liegen. */
    public static func belege(_ medien: [Medium], dokumente: Set<String>, schutz: Schutz = Schutz()) -> [Einsortieren] {
        let ids = medien.filter {
            dokumente.contains($0.id) && !$0.alben.contains(Alben.dokumente) && !schutz.deckt($0) && !$0.alben.contains(Alben.papierkorb)
        }.map(\.id).sorted()
        return ids.isEmpty ? [] : [Einsortieren(album: Alben.dokumente, ids: ids)]
    }
}
