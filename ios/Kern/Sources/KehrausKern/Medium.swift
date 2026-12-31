import Foundation

/** Was für ein Eintrag der Fotomediathek. */
public enum Art: String, Codable, Sendable, CaseIterable {
    case foto, video, screenshot, bildschirmaufnahme

    public var titel: String {
        switch self {
        case .foto: return "Fotos"
        case .video: return "Videos"
        case .screenshot: return "Screenshots"
        case .bildschirmaufnahme: return "Bildschirmaufnahmen"
        }
    }
}

/** Ein Foto oder Video der Mediathek, so wie die Regeln es sehen. */
public struct Medium: Hashable, Codable, Sendable, Identifiable {
    /** Kennung aus der Mediathek (PHAsset.localIdentifier). */
    public let id: String
    public let art: Art
    public let erstellt: Date
    /** Größe der Originaldatei; 0, wenn unbekannt (etwa nur in iCloud). */
    public let bytes: Int64
    public let breite: Int
    public let hoehe: Int
    /** Favoriten fasst keine Regel an. */
    public let favorit: Bool
    /** Namen der eigenen Alben, in denen der Eintrag liegt, etwa „WhatsApp“. */
    public let alben: Set<String>
    /** Kennung der Serie bei Serienbildern. */
    public let serie: String?
    /** In einer Serie das ausgewählte (oder vom iPhone vorgeschlagene) Bild. */
    public let serieAuswahl: Bool

    public init(
        id: String, art: Art, erstellt: Date, bytes: Int64 = 0, breite: Int = 0, hoehe: Int = 0,
        favorit: Bool = false, alben: Set<String> = [], serie: String? = nil, serieAuswahl: Bool = false
    ) {
        self.id = id
        self.art = art
        self.erstellt = erstellt
        self.bytes = bytes
        self.breite = breite
        self.hoehe = hoehe
        self.favorit = favorit
        self.alben = alben
        self.serie = serie
        self.serieAuswahl = serieAuswahl
    }

    public var pixel: Int64 { Int64(breite) * Int64(hoehe) }

    public var istBild: Bool { art == .foto || art == .screenshot }
}

/** Was keine Regel und keine Sortierung anfasst: einzelne Einträge und ganze Alben. Favoriten sind immer geschützt. */
public struct Schutz: Codable, Equatable, Sendable {
    public var medien: Set<String>
    public var alben: Set<String>

    public init(medien: Set<String> = [], alben: Set<String> = []) {
        self.medien = medien
        self.alben = alben
    }

    public func deckt(_ m: Medium) -> Bool {
        m.favorit || medien.contains(m.id) || !alben.isDisjoint(with: m.alben)
    }
}

/** Alben, die Kehraus selbst anlegt – alle im Ordner „Kehraus“ der Mediathek. */
public enum Alben {
    public static let ordner = "Kehraus"
    public static let papierkorb = "Kehraus Papierkorb"
    public static let dokumente = "Dokumente"
    public static let whatsappBehalten = "WhatsApp behalten"
    public static let whatsapp = "WhatsApp"
    public static let screenshotPraefix = "Screenshots "

    /** Album für Screenshots eines Monats, etwa „Screenshots 2026-10“. */
    public static func screenshots(_ datum: Date, kalender: Calendar = .current) -> String {
        let k = kalender.dateComponents([.year, .month], from: datum)
        return screenshotPraefix + String(format: "%04d-%02d", k.year ?? 0, k.month ?? 0)
    }

    public static func eigenes(_ name: String) -> Bool {
        name == papierkorb || name == dokumente || name == whatsappBehalten || name.hasPrefix(screenshotPraefix)
    }
}
