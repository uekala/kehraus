import Foundation

/** Graustufenbild, zeilenweise, Werte 0 bis 255. */
public struct Grau: Sendable {
    public let breite: Int
    public let hoehe: Int
    public let punkte: [Int]

    public init(breite: Int, hoehe: Int, punkte: [Int]) {
        precondition(breite > 0 && hoehe > 0 && punkte.count == breite * hoehe, "Bildgröße passt nicht")
        self.breite = breite
        self.hoehe = hoehe
        self.punkte = punkte
    }

    public subscript(x: Int, y: Int) -> Int { punkte[y * breite + x] }

    /** Verkleinert auf [b] × [h]; jeder neue Punkt ist der Mittelwert seines Feldes. */
    public func verkleinert(_ b: Int, _ h: Int) -> Grau {
        precondition(b >= 1 && b <= breite && h >= 1 && h <= hoehe, "Nur verkleinern")
        var aus = [Int](repeating: 0, count: b * h)
        for y in 0..<h {
            let y0 = y * hoehe / h, y1 = (y + 1) * hoehe / h
            for x in 0..<b {
                let x0 = x * breite / b, x1 = (x + 1) * breite / b
                var summe = 0
                for yy in y0..<y1 { for xx in x0..<x1 { summe += self[xx, yy] } }
                aus[y * b + x] = summe / ((y1 - y0) * (x1 - x0))
            }
        }
        return Grau(breite: b, hoehe: h, punkte: aus)
    }
}

/**
 * Abdruck eines Fotos: 128 Bit, die beschreiben, wo es von links nach rechts und von oben nach unten heller wird.
 * Fast gleiche Bilder unterscheiden sich in wenigen Bits, verschiedene in etwa der Hälfte. [flach] heißt: zu wenig
 * Helligkeitsunterschiede (Wand, Himmel, Nachtaufnahme) – der Abdruck taugt nicht zum Vergleichen.
 */
public struct Abdruck: Codable, Equatable, Sendable {
    public let quer: UInt64
    public let runter: UInt64
    public let schaerfe: Int
    public let flach: Bool

    public init(quer: UInt64, runter: UInt64, schaerfe: Int, flach: Bool) {
        self.quer = quer
        self.runter = runter
        self.schaerfe = schaerfe
        self.flach = flach
    }
}

/** Findet Fotos, die sich ähnlich sehen: Serien kurz hintereinander und dasselbe Bild in anderer Größe oder Qualität. */
public enum Aehnlich {
    /** Kantenlänge, auf die ein Foto vor dem Vergleich gebracht wird. */
    public static let seite = 128
    /** So viele der 128 Bits dürfen abweichen, damit zwei Fotos immer als gleich gelten. */
    public static let nah = 10
    /** Großzügiger für Serien: Fotos höchstens [serieSekunden] auseinander. */
    public static let serie = 24
    public static let serieSekunden: TimeInterval = 120
    private static let mindestKontrast = 30

    /** Welche Einträge verglichen werden: Fotos, keine Screenshots, keine einsortierten Belege. */
    public static func kandidaten(_ medien: [Medium]) -> [Medium] {
        medien.filter { $0.art == .foto && $0.breite > 0 && $0.hoehe > 0 && !$0.alben.contains(Alben.dokumente) }
    }

    /** Abdruck aus dem auf [seite] × [seite] gebrachten, richtig herum gedrehten Bild. */
    public static func abdruck(_ bild: Grau) -> Abdruck {
        let breit = bild.verkleinert(9, 8)
        let hoch = bild.verkleinert(8, 9)
        var quer: UInt64 = 0
        for y in 0..<8 { for x in 0..<8 { quer = (quer << 1) | (breit[x, y] < breit[x + 1, y] ? 1 : 0) } }
        var runter: UInt64 = 0
        for y in 0..<8 { for x in 0..<8 { runter = (runter << 1) | (hoch[x, y] < hoch[x, y + 1] ? 1 : 0) } }
        let kontrast = (breit.punkte.max() ?? 0) - (breit.punkte.min() ?? 0)
        return Abdruck(quer: quer, runter: runter, schaerfe: schaerfe(bild), flach: kontrast < mindestKontrast)
    }

    /** Wie stark sich benachbarte Punkte unterscheiden: je größer, desto schärfer. Nur unter ähnlichen Fotos vergleichbar. */
    public static func schaerfe(_ bild: Grau) -> Int {
        guard bild.breite >= 3, bild.hoehe >= 3 else { return 0 }
        var summe = 0.0, quadrate = 0.0, n = 0.0
        for y in 1..<(bild.hoehe - 1) {
            for x in 1..<(bild.breite - 1) {
                let v = Double(4 * bild[x, y] - bild[x - 1, y] - bild[x + 1, y] - bild[x, y - 1] - bild[x, y + 1])
                summe += v
                quadrate += v * v
                n += 1
            }
        }
        let mittel = summe / n
        return Int(quadrate / n - mittel * mittel)
    }

    public static func abstand(_ a: Abdruck, _ b: Abdruck) -> Int {
        (a.quer ^ b.quer).nonzeroBitCount + (a.runter ^ b.runter).nonzeroBitCount
    }

    /** Gleiches Seitenverhältnis (auf 10 %): Hoch- und Querformat zeigen nie dasselbe Bild. */
    static func gleichesFormat(_ a: Medium, _ b: Medium) -> Bool {
        let ra = Int64(a.breite) * Int64(b.hoehe)
        let rb = Int64(b.breite) * Int64(a.hoehe)
        return abs(ra - rb) * 10 <= max(ra, rb)
    }

    /**
     * Bildet Gruppen ähnlicher Fotos, die mit dem meisten einsparbaren Platz zuerst. Es bleibt das Foto mit der
     * höchsten Auflösung, bei gleicher Auflösung das schärfste, dann das ältere.
     */
    public static func gruppen(_ medien: [Medium], abdruecke: [String: Abdruck], schutz: Schutz = Schutz()) -> [Gruppe] {
        let paare = kandidaten(medien).compactMap { m -> (Medium, Abdruck)? in
            guard let a = abdruecke[m.id], !a.flach else { return nil }
            return (m, a)
        }.sorted { $0.0.erstellt < $1.0.erstellt }
        let liste = paare.map { $0.0 }
        var verbund = Verbund(paare.count)
        for i in paare.indices {
            let (a, pa) = paare[i]
            for j in (i + 1)..<max(i + 1, paare.count) {
                let (b, pb) = paare[j]
                let d = abstand(pa, pb)
                guard d <= serie, gleichesFormat(a, b) else { continue }
                if d <= nah || b.erstellt.timeIntervalSince(a.erstellt) <= serieSekunden { verbund.verbinde(i, j) }
            }
        }
        return gruppiere(liste, verbund.gruppen(), schutz: schutz) { x, y in
            let a = paare[x], b = paare[y]
            if a.0.pixel != b.0.pixel { return a.0.pixel > b.0.pixel }
            if a.1.schaerfe != b.1.schaerfe { return a.1.schaerfe > b.1.schaerfe }
            return (a.0.erstellt, a.0.id) < (b.0.erstellt, b.0.id)
        }
    }
}

/**
 * Gleiches Motiv: dieselbe Szene aus anderem Winkel. Vergleicht Merkmale, die das Bildmodell des iPhones
 * (Vision, Feature Print) auf dem Gerät berechnet, per Kosinus-Ähnlichkeit – nur für Fotos, die höchstens
 * [maxMinuten] auseinander liegen.
 */
public enum Motiv {
    public static let standardSchwelle: Float = 0.85
    public static let maxMinuten: Double = 20

    public static func kosinus(_ a: [Float], _ b: [Float]) -> Float {
        guard a.count == b.count, !a.isEmpty else { return 0 }
        var ab: Float = 0, aa: Float = 0, bb: Float = 0
        for i in a.indices {
            ab += a[i] * b[i]
            aa += a[i] * a[i]
            bb += b[i] * b[i]
        }
        let n = (aa * bb).squareRoot()
        return n > 0 ? ab / n : 0
    }

    /** Fotos, für die sich Merkmale lohnen: nur solche mit einem anderen Foto höchstens [maxMinuten] daneben. */
    public static func braucheMerkmale(_ medien: [Medium]) -> [Medium] {
        let liste = Aehnlich.kandidaten(medien).sorted { $0.erstellt < $1.erstellt }
        let fenster = maxMinuten * 60
        return liste.indices.filter { i in
            (i > 0 && liste[i].erstellt.timeIntervalSince(liste[i - 1].erstellt) <= fenster)
                || (i + 1 < liste.count && liste[i + 1].erstellt.timeIntervalSince(liste[i].erstellt) <= fenster)
        }.map { liste[$0] }
    }

    public static func gruppen(
        _ medien: [Medium], merkmale: [String: [Float]], schwelle: Float = standardSchwelle, schutz: Schutz = Schutz()
    ) -> [Gruppe] {
        let liste = Aehnlich.kandidaten(medien).filter { merkmale[$0.id] != nil }.sorted { $0.erstellt < $1.erstellt }
        let fenster = maxMinuten * 60
        var verbund = Verbund(liste.count)
        for i in liste.indices {
            guard let va = merkmale[liste[i].id] else { continue }
            var j = i + 1
            while j < liste.count, liste[j].erstellt.timeIntervalSince(liste[i].erstellt) <= fenster {
                if let vb = merkmale[liste[j].id], kosinus(va, vb) >= schwelle { verbund.verbinde(i, j) }
                j += 1
            }
        }
        return gruppiere(liste, verbund.gruppen(), schutz: schutz) { x, y in
            let a = liste[x], b = liste[y]
            if a.pixel != b.pixel { return a.pixel > b.pixel }
            if a.bytes != b.bytes { return a.bytes > b.bytes }
            return (a.erstellt, a.id) < (b.erstellt, b.id)
        }
    }
}
