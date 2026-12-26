import Foundation
import KehrausKern

/** Einstellungen der App. Nach der Installation ist alles aus. */
struct Einstellungen: Codable, Equatable {
    var regeln: [Regel: RegelEinstellung] = [:]
    var sortierungen: [Sortierung: Bool] = [:]
    var motivSchwelle: Float = Motiv.standardSchwelle

    func regel(_ r: Regel) -> RegelEinstellung { regeln[r] ?? r.standard }
    func sortiert(_ s: Sortierung) -> Bool { sortierungen[s] ?? false }
}

/** Legt Einstellungen und Zwischenergebnisse als Dateien in „Application Support“ ab. */
enum Ablage {
    private static let ordner: URL = {
        let url = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Kehraus", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }()

    static func lesen<T: Decodable>(_ name: String, als: T.Type) -> T? {
        guard let daten = try? Data(contentsOf: ordner.appendingPathComponent(name)) else { return nil }
        return try? PropertyListDecoder().decode(T.self, from: daten)
    }

    static func schreiben<T: Encodable>(_ name: String, _ wert: T) {
        let encoder = PropertyListEncoder()
        encoder.outputFormat = .binary
        guard let daten = try? encoder.encode(wert) else { return }
        try? daten.write(to: ordner.appendingPathComponent(name), options: .atomic)
    }
}
