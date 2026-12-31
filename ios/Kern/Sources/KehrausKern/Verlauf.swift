import Foundation

/** Was wann einsortiert, in den Papierkorb gelegt, zurückgelegt oder gelöscht wurde. */
public struct Eintrag: Codable, Equatable, Sendable, Identifiable {
    public enum Aktion: String, Codable, Sendable {
        case einsortiert, papierkorb, zurueckgelegt, geloescht, zurueckgenommen
    }

    public let id: UUID
    public let datum: Date
    public let aktion: Aktion
    public let text: String
    public let anzahl: Int
    public let bytes: Int64
    /** Album, in das einsortiert wurde, und die Einträge – damit sich eine Sortierung zurücknehmen lässt. */
    public let album: String?
    public let ids: [String]

    public init(
        id: UUID = UUID(), datum: Date, aktion: Aktion, text: String, anzahl: Int, bytes: Int64 = 0,
        album: String? = nil, ids: [String] = []
    ) {
        self.id = id
        self.datum = datum
        self.aktion = aktion
        self.text = text
        self.anzahl = anzahl
        self.bytes = bytes
        self.album = album
        self.ids = ids
    }

    /** Ob sich der Eintrag zurücknehmen lässt: Einsortiertes und in den Papierkorb Gelegtes. */
    public var umkehrbar: Bool { (aktion == .einsortiert || aktion == .papierkorb) && album != nil && !ids.isEmpty }
}

public struct Verlauf: Codable, Equatable, Sendable {
    public static let hoechstens = 500
    public private(set) var eintraege: [Eintrag]

    public init(eintraege: [Eintrag] = []) { self.eintraege = eintraege }

    /** Neueste zuerst; ältere fallen jenseits von [hoechstens] weg. */
    public mutating func neu(_ e: Eintrag) {
        eintraege.insert(e, at: 0)
        if eintraege.count > Self.hoechstens { eintraege.removeLast(eintraege.count - Self.hoechstens) }
    }

    /** Markiert einen Eintrag als zurückgenommen, damit er nicht zweimal zurückgenommen wird. */
    public mutating func zurueckgenommen(_ id: UUID, jetzt: Date) {
        guard let i = eintraege.firstIndex(where: { $0.id == id }) else { return }
        let alt = eintraege[i]
        eintraege[i] = Eintrag(id: alt.id, datum: alt.datum, aktion: .zurueckgenommen, text: alt.text, anzahl: alt.anzahl, bytes: alt.bytes)
        neu(Eintrag(datum: jetzt, aktion: .zurueckgelegt, text: "Zurückgenommen: \(alt.text)", anzahl: alt.anzahl, bytes: alt.bytes))
    }
}

public enum Format {
    /** Größe auf Deutsch, etwa „1,2 GB“ oder „830 MB“. */
    public static func bytes(_ b: Int64) -> String {
        let einheiten = ["Byte", "KB", "MB", "GB", "TB"]
        var wert = Double(max(b, 0))
        var i = 0
        while wert >= 1000 && i < einheiten.count - 1 {
            wert /= 1024
            i += 1
        }
        if i == 0 { return "\(Int(wert)) Byte" }
        let text = wert < 10 ? String(format: "%.1f", wert) : String(Int(wert.rounded()))
        return text.replacingOccurrences(of: ".", with: ",") + " " + einheiten[i]
    }

    /** „1 Foto“, „3 Fotos“. */
    public static func anzahl(_ n: Int, _ eins: String, _ viele: String) -> String { "\(n) \(n == 1 ? eins : viele)" }
}

/** Platz nach Art der Einträge. */
public struct Belegung: Equatable, Sendable {
    public let nachArt: [Art: (anzahl: Int, bytes: Int64)]

    public static func == (a: Belegung, b: Belegung) -> Bool {
        Art.allCases.allSatisfy { a.nachArt[$0]?.anzahl == b.nachArt[$0]?.anzahl && a.nachArt[$0]?.bytes == b.nachArt[$0]?.bytes }
    }

    public init(_ medien: [Medium]) {
        var n: [Art: (anzahl: Int, bytes: Int64)] = [:]
        for m in medien {
            let alt = n[m.art] ?? (0, 0)
            n[m.art] = (alt.anzahl + 1, alt.bytes + m.bytes)
        }
        nachArt = n
    }

    public var bytes: Int64 { nachArt.values.reduce(0) { $0 + $1.bytes } }
}
