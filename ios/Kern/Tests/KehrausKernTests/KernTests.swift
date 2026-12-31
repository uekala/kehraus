import XCTest
@testable import KehrausKern

private let jetzt = Date(timeIntervalSince1970: 1_797_000_000) // Dezember 2026
private func vor(_ tage: Double) -> Date { jetzt.addingTimeInterval(-tage * Regeln.tag) }
private var berlin: Calendar {
    var k = Calendar(identifier: .gregorian)
    k.timeZone = TimeZone(identifier: "Europe/Berlin")!
    return k
}

final class RegelnTests: XCTestCase {
    func testScreenshotsNachAlter() {
        let medien = [
            Medium(id: "alt", art: .screenshot, erstellt: vor(40)),
            Medium(id: "neu", art: .screenshot, erstellt: vor(5)),
            Medium(id: "aufnahme", art: .bildschirmaufnahme, erstellt: vor(31)),
            Medium(id: "foto", art: .foto, erstellt: vor(100)),
        ]
        let t = Regeln.treffer(.screenshots, in: medien, einstellung: Regel.screenshots.standard, jetzt: jetzt)
        XCTAssertEqual(t.map(\.id), ["alt", "aufnahme"])
    }

    func testSchutzFavoritenUndPapierkorbBleibenDraussen() {
        let medien = [
            Medium(id: "fav", art: .screenshot, erstellt: vor(40), favorit: true),
            Medium(id: "geschuetzt", art: .screenshot, erstellt: vor(40)),
            Medium(id: "album", art: .screenshot, erstellt: vor(40), alben: ["Wichtig"]),
            Medium(id: "korb", art: .screenshot, erstellt: vor(40), alben: [Alben.papierkorb]),
            Medium(id: "frei", art: .screenshot, erstellt: vor(40)),
        ]
        let schutz = Schutz(medien: ["geschuetzt"], alben: ["Wichtig"])
        let t = Regeln.treffer(.screenshots, in: medien, einstellung: Regel.screenshots.standard, jetzt: jetzt, schutz: schutz)
        XCTAssertEqual(t.map(\.id), ["frei"])
    }

    func testGrosseVideos() {
        let mb: Int64 = 1024 * 1024
        let medien = [
            Medium(id: "gross", art: .video, erstellt: vor(200), bytes: 300 * mb),
            Medium(id: "klein", art: .video, erstellt: vor(200), bytes: 50 * mb),
            Medium(id: "frisch", art: .video, erstellt: vor(10), bytes: 900 * mb),
        ]
        let t = Regeln.treffer(.grosseVideos, in: medien, einstellung: Regel.grosseVideos.standard, jetzt: jetzt)
        XCTAssertEqual(t.map(\.id), ["gross"])
    }

    func testWhatsappOhneBehalten() {
        let medien = [
            Medium(id: "wa", art: .foto, erstellt: vor(90), alben: [Alben.whatsapp]),
            Medium(id: "behalten", art: .foto, erstellt: vor(90), alben: [Alben.whatsapp, Alben.whatsappBehalten]),
            Medium(id: "kamera", art: .foto, erstellt: vor(90)),
        ]
        let t = Regeln.treffer(.whatsapp, in: medien, einstellung: Regel.whatsapp.standard, jetzt: jetzt)
        XCTAssertEqual(t.map(\.id), ["wa"])
    }

    func testSerienNurMitAuswahl() {
        let medien = [
            Medium(id: "a1", art: .foto, erstellt: vor(1), serie: "A", serieAuswahl: true),
            Medium(id: "a2", art: .foto, erstellt: vor(1), serie: "A"),
            Medium(id: "b1", art: .foto, erstellt: vor(1), serie: "B"),
            Medium(id: "b2", art: .foto, erstellt: vor(1), serie: "B"),
        ]
        let t = Regeln.treffer(.serien, in: medien, einstellung: Regel.serien.standard, jetzt: jetzt)
        XCTAssertEqual(t.map(\.id), ["a2"])
    }
}

final class AehnlichTests: XCTestCase {
    /** Verlauf von dunkel nach hell mit etwas Muster, verschiebbar. */
    private func bild(_ versatz: Int = 0, umgedreht: Bool = false) -> Grau {
        let s = Aehnlich.seite
        var p = [Int](repeating: 0, count: s * s)
        for y in 0..<s {
            for x in 0..<s {
                let xx = umgedreht ? s - 1 - x : x
                p[y * s + x] = min(255, max(0, (xx * 2 + y + versatz) % 256 / 2 + ((xx / 16 + y / 16) % 2) * 60))
            }
        }
        return Grau(breite: s, hoehe: s, punkte: p)
    }

    func testGleicheBilderHabenKleinenAbstand() {
        let a = Aehnlich.abdruck(bild())
        let b = Aehnlich.abdruck(bild(2))
        let c = Aehnlich.abdruck(bild(umgedreht: true))
        XCTAssertLessThanOrEqual(Aehnlich.abstand(a, b), Aehnlich.nah)
        XCTAssertGreaterThan(Aehnlich.abstand(a, c), Aehnlich.serie)
    }

    func testFlachesBildTaugtNicht() {
        let s = Aehnlich.seite
        XCTAssertTrue(Aehnlich.abdruck(Grau(breite: s, hoehe: s, punkte: .init(repeating: 120, count: s * s))).flach)
    }

    func testGruppeBehaeltHoechsteAufloesung() {
        let a = Aehnlich.abdruck(bild())
        let anders = Aehnlich.abdruck(bild(umgedreht: true))
        let medien = [
            Medium(id: "klein", art: .foto, erstellt: vor(10), bytes: 100, breite: 400, hoehe: 300),
            Medium(id: "gross", art: .foto, erstellt: vor(300), bytes: 900, breite: 4000, hoehe: 3000),
            Medium(id: "fremd", art: .foto, erstellt: vor(10), bytes: 500, breite: 4000, hoehe: 3000),
            Medium(id: "hoch", art: .foto, erstellt: vor(10), bytes: 500, breite: 3000, hoehe: 4000),
        ]
        let g = Aehnlich.gruppen(medien, abdruecke: ["klein": a, "gross": a, "fremd": anders, "hoch": a])
        XCTAssertEqual(g.count, 1)
        XCTAssertEqual(g[0].behalten.id, "gross")
        XCTAssertEqual(g[0].weg.map(\.id), ["klein"])
    }

    func testGeschuetztesBleibtImmer() {
        let a = Aehnlich.abdruck(bild())
        let medien = [
            Medium(id: "x", art: .foto, erstellt: vor(10), breite: 4000, hoehe: 3000),
            Medium(id: "y", art: .foto, erstellt: vor(10), breite: 400, hoehe: 300, favorit: true),
        ]
        XCTAssertTrue(Aehnlich.gruppen(medien, abdruecke: ["x": a, "y": a]).isEmpty)
    }

    func testGruppeOhne() {
        let g = Gruppe(behalten: Medium(id: "a", art: .foto, erstellt: jetzt), weg: [
            Medium(id: "b", art: .foto, erstellt: jetzt), Medium(id: "c", art: .foto, erstellt: jetzt),
        ])
        XCTAssertEqual(g.ohne(["a"])?.behalten.id, "b")
        XCTAssertEqual(g.ohne(["a"])?.weg.map(\.id), ["c"])
        XCTAssertNil(g.ohne(["b", "c"]))
    }
}

final class MotivTests: XCTestCase {
    func testKosinus() {
        XCTAssertEqual(Motiv.kosinus([1, 0], [1, 0]), 1, accuracy: 1e-6)
        XCTAssertEqual(Motiv.kosinus([1, 0], [0, 1]), 0, accuracy: 1e-6)
        XCTAssertEqual(Motiv.kosinus([1, 0], [1]), 0)
    }

    func testNurImZeitfenster() {
        let t0 = vor(5)
        let medien = [
            Medium(id: "a", art: .foto, erstellt: t0, bytes: 10, breite: 100, hoehe: 100),
            Medium(id: "b", art: .foto, erstellt: t0.addingTimeInterval(300), bytes: 20, breite: 100, hoehe: 100),
            Medium(id: "c", art: .foto, erstellt: t0.addingTimeInterval(3 * 3600), bytes: 30, breite: 100, hoehe: 100),
        ]
        let v: [Float] = [1, 0.1, 0]
        let g = Motiv.gruppen(medien, merkmale: ["a": v, "b": v, "c": v])
        XCTAssertEqual(g.count, 1)
        XCTAssertEqual(g[0].behalten.id, "b")
        XCTAssertEqual(g[0].weg.map(\.id), ["a"])
        XCTAssertEqual(Motiv.braucheMerkmale(medien).map(\.id), ["a", "b"])
    }
}

final class SortierenTests: XCTestCase {
    func testBelegeErkennen() {
        XCTAssertTrue(Belege.istDokument("REWE Markt Kassenbon Summe EUR 12,99 Bar Rückgeld 7,01 Datum 12.12.2026 Vielen Dank für Ihren Einkauf bis bald"))
        XCTAssertFalse(Belege.istDokument("Alles Gute zum Geburtstag"))
        XCTAssertFalse(Belege.istDokument("Barcelona Strand Sommer"))
    }

    func testBelegKandidaten() {
        let medien = [
            Medium(id: "alt", art: .foto, erstellt: vor(3)),
            Medium(id: "heute", art: .foto, erstellt: jetzt),
            Medium(id: "geprueft", art: .foto, erstellt: vor(3)),
            Medium(id: "screen", art: .screenshot, erstellt: vor(3)),
        ]
        XCTAssertEqual(Belege.kandidaten(medien, geprueft: ["geprueft"], jetzt: jetzt).map(\.id), ["alt"])
    }

    func testScreenshotsNachMonat() {
        let k = berlin
        let okt = k.date(from: DateComponents(year: 2026, month: 10, day: 3))!
        let dez = k.date(from: DateComponents(year: 2026, month: 12, day: 1))!
        let medien = [
            Medium(id: "okt", art: .screenshot, erstellt: okt),
            Medium(id: "okt2", art: .screenshot, erstellt: okt, alben: ["Screenshots 2026-10"]),
            Medium(id: "dez", art: .screenshot, erstellt: dez),
        ]
        let plan = Sortieren.screenshots(medien, jetzt: jetzt, kalender: k)
        XCTAssertEqual(plan, [Einsortieren(album: "Screenshots 2026-10", ids: ["okt"])])
    }

    func testBelegePlan() {
        let medien = [
            Medium(id: "a", art: .foto, erstellt: vor(3)),
            Medium(id: "b", art: .foto, erstellt: vor(3), alben: [Alben.dokumente]),
        ]
        XCTAssertEqual(Sortieren.belege(medien, dokumente: ["a", "b"]), [Einsortieren(album: Alben.dokumente, ids: ["a"])])
    }
}

final class VerlaufTests: XCTestCase {
    func testFormat() {
        XCTAssertEqual(Format.bytes(0), "0 Byte")
        XCTAssertEqual(Format.bytes(1536), "1,5 KB")
        XCTAssertEqual(Format.bytes(830 * 1024 * 1024), "830 MB")
        XCTAssertEqual(Format.bytes(Int64(1.2 * 1024 * 1024 * 1024)), "1,2 GB")
        XCTAssertEqual(Format.anzahl(1, "Foto", "Fotos"), "1 Foto")
    }

    func testVerlaufBegrenztUndZuruecknehmen() {
        var v = Verlauf()
        for i in 0..<(Verlauf.hoechstens + 5) { v.neu(Eintrag(datum: jetzt, aktion: .geloescht, text: "\(i)", anzahl: 1)) }
        XCTAssertEqual(v.eintraege.count, Verlauf.hoechstens)
        let e = Eintrag(datum: jetzt, aktion: .einsortiert, text: "Screenshots", anzahl: 2, album: "Screenshots 2026-10", ids: ["a", "b"])
        v.neu(e)
        XCTAssertTrue(v.eintraege[0].umkehrbar)
        v.zurueckgenommen(e.id, jetzt: jetzt)
        XCTAssertEqual(v.eintraege[0].aktion, .zurueckgelegt)
        XCTAssertFalse(v.eintraege[1].umkehrbar)
    }

    func testBelegung() {
        let b = Belegung([
            Medium(id: "a", art: .foto, erstellt: jetzt, bytes: 10),
            Medium(id: "b", art: .foto, erstellt: jetzt, bytes: 5),
            Medium(id: "c", art: .video, erstellt: jetzt, bytes: 100),
        ])
        XCTAssertEqual(b.bytes, 115)
        XCTAssertEqual(b.nachArt[.foto]?.anzahl, 2)
    }
}
