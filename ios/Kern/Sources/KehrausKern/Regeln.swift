import Foundation

/** Die Regeln der iOS-App. Sie empfehlen nur; in den Papierkorb kommt erst, was man bestätigt. */
public enum Regel: String, Codable, Sendable, CaseIterable, Identifiable {
    case screenshots, grosseVideos, whatsapp, serien, aehnlich, motiv

    public var id: String { rawValue }

    public var titel: String {
        switch self {
        case .screenshots: return "Screenshots"
        case .grosseVideos: return "Große Videos"
        case .whatsapp: return "WhatsApp · Bilder und Videos"
        case .serien: return "Serienbilder"
        case .aehnlich: return "Fast gleiche Fotos"
        case .motiv: return "Gleiches Motiv"
        }
    }

    public var beschreibung: String {
        switch self {
        case .screenshots: return "Bildschirmfotos und Bildschirmaufnahmen"
        case .grosseVideos: return "Videos ab einer Größe"
        case .whatsapp: return "Album „WhatsApp“, außer „WhatsApp behalten“"
        case .serien: return "Bilder einer Serie, die nicht ausgewählt sind"
        case .aehnlich: return "Dasselbe Bild doppelt oder in anderer Größe, Serien kurz hintereinander"
        case .motiv: return "Dieselbe Szene aus anderem Winkel, wenige Minuten auseinander"
        }
    }

    /** Ob die Regel eine Altersgrenze kennt. */
    public var hatFrist: Bool { self == .screenshots || self == .grosseVideos || self == .whatsapp }

    /** Gruppen-Regeln vergleichen Fotos und behalten jeweils das beste. */
    public var vergleicht: Bool { self == .aehnlich || self == .motiv }

    public var standard: RegelEinstellung {
        switch self {
        case .screenshots: return RegelEinstellung(tage: 30)
        case .grosseVideos: return RegelEinstellung(tage: 180, mindestMB: 200)
        case .whatsapp: return RegelEinstellung(tage: 60)
        case .serien, .aehnlich, .motiv: return RegelEinstellung(tage: 0)
        }
    }
}

/** Schalter und Grenzen einer Regel. Nach der Installation ist jede Regel aus. */
public struct RegelEinstellung: Codable, Equatable, Sendable {
    public var an: Bool
    public var tage: Int
    public var mindestMB: Int

    public init(an: Bool = false, tage: Int, mindestMB: Int = 0) {
        self.an = an
        self.tage = tage
        self.mindestMB = mindestMB
    }
}

public enum Regeln {
    public static let tag: TimeInterval = 24 * 60 * 60

    /**
     * Was eine einfache Regel gerade treffen würde, älteste zuerst. Geschütztes, Favoriten und was schon im
     * Papierkorb liegt, bleiben außen vor. Gruppen-Regeln ([Regel.vergleicht]) liefern hier nichts – dafür gibt es
     * [Aehnlich] und [Motiv].
     */
    public static func treffer(
        _ regel: Regel, in medien: [Medium], einstellung: RegelEinstellung, jetzt: Date, schutz: Schutz = Schutz()
    ) -> [Medium] {
        let grenze = jetzt.addingTimeInterval(-Double(einstellung.tage) * tag)
        let frei = medien.filter { !schutz.deckt($0) && !$0.alben.contains(Alben.papierkorb) }
        let treffer: [Medium]
        switch regel {
        case .screenshots:
            treffer = frei.filter { ($0.art == .screenshot || $0.art == .bildschirmaufnahme) && $0.erstellt < grenze }
        case .grosseVideos:
            let mindest = Int64(einstellung.mindestMB) * 1024 * 1024
            treffer = frei.filter { $0.art == .video && $0.bytes >= mindest && $0.erstellt < grenze }
        case .whatsapp:
            treffer = frei.filter {
                $0.alben.contains(Alben.whatsapp) && !$0.alben.contains(Alben.whatsappBehalten) && $0.erstellt < grenze
            }
        case .serien:
            // Nur Serien, in denen ein Bild ausgewählt ist – sonst wüsste niemand, welches bleiben soll.
            let mitAuswahl = Set(medien.filter { $0.serieAuswahl }.compactMap { $0.serie })
            treffer = frei.filter { m in
                guard let s = m.serie else { return false }
                return !m.serieAuswahl && mitAuswahl.contains(s)
            }
        case .aehnlich, .motiv:
            treffer = []
        }
        return treffer.sorted { ($0.erstellt, $0.id) < ($1.erstellt, $1.id) }
    }

    public static func bytes(_ medien: [Medium]) -> Int64 { medien.reduce(0) { $0 + $1.bytes } }
}

/** Fotos, die sich ähnlich sehen: [behalten] ist das beste, [weg] kann in den Papierkorb – beste zuerst. */
public struct Gruppe: Hashable, Sendable, Identifiable {
    public let behalten: Medium
    public let weg: [Medium]

    public init(behalten: Medium, weg: [Medium]) {
        self.behalten = behalten
        self.weg = weg
    }

    public var id: String { behalten.id }
    public var bytes: Int64 { Regeln.bytes(weg) }

    /** Die Gruppe ohne [fort]; null, wenn danach nichts mehr weg kann. */
    public func ohne(_ fort: Set<String>, schutz: Schutz = Schutz()) -> Gruppe? {
        let rest = ([behalten] + weg).filter { !fort.contains($0.id) }
        guard let erstes = rest.first else { return nil }
        let w = rest.dropFirst().filter { !schutz.deckt($0) }
        return w.isEmpty ? nil : Gruppe(behalten: erstes, weg: Array(w))
    }
}

/** Fügt Paare zu Gruppen zusammen (Union-Find). */
struct Verbund {
    private var eltern: [Int]

    init(_ anzahl: Int) { eltern = Array(0..<anzahl) }

    mutating func wurzel(_ i: Int) -> Int {
        var r = i
        while eltern[r] != r { r = eltern[r] }
        var c = i
        while eltern[c] != r {
            let n = eltern[c]
            eltern[c] = r
            c = n
        }
        return r
    }

    mutating func verbinde(_ a: Int, _ b: Int) {
        let ra = wurzel(a)
        let rb = wurzel(b)
        if ra != rb { eltern[rb] = ra }
    }

    mutating func gruppen() -> [[Int]] {
        var g: [Int: [Int]] = [:]
        for i in eltern.indices { g[wurzel(i), default: []].append(i) }
        return g.values.filter { $0.count > 1 }.map { $0.sorted() }.sorted { $0[0] < $1[0] }
    }
}

/**
 * Macht aus verbundenen Fotos Gruppen, die mit dem meisten einsparbaren Platz zuerst. [besser] ordnet die Fotos
 * einer Gruppe, das erste bleibt. Geschütztes kann das Foto sein, das bleibt, aber nie eines, das weg kann.
 */
func gruppiere(_ medien: [Medium], _ teile: [[Int]], schutz: Schutz, besser: (Int, Int) -> Bool) -> [Gruppe] {
    teile.compactMap { teil -> Gruppe? in
        let sortiert = teil.sorted(by: besser)
        let weg = sortiert.dropFirst().map { medien[$0] }.filter { !schutz.deckt($0) && !$0.alben.contains(Alben.papierkorb) }
        return weg.isEmpty ? nil : Gruppe(behalten: medien[sortiert[0]], weg: weg)
    }.sorted { ($1.bytes, $0.behalten.id) < ($0.bytes, $1.behalten.id) }
}
