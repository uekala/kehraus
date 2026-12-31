import Foundation
import Observation
import Photos
import KehrausKern

/** Kurzer Hinweis unten am Bildschirm, wahlweise mit „Rückgängig“. */
struct Hinweis: Identifiable, Equatable {
    let id = UUID()
    let text: String
    var rueckgaengig: UUID? = nil
}

/** Zustand der App. Schwere Arbeit läuft im Hintergrund, Ergebnisse landen hier. */
@Observable
@MainActor
final class Modell {
    var status: PHAuthorizationStatus = Mediathek.status
    var medien: [Medium] = []
    var alben: [String] = []
    var treffer: [Regel: [Medium]] = [:]
    var gruppen: [Regel: [Gruppe]] = [:]
    /** Was gerade läuft, und wie weit (0…1), falls bekannt. */
    var laeuft: String?
    var fortschritt: Double?
    var hinweis: Hinweis?

    /** Gespeichert wird über [einstellungenGeaendert] und Co., die die Oberfläche bei jeder Änderung aufruft. */
    var einstellungen: Einstellungen
    var schutz: Schutz
    var verlauf: Verlauf

    private var groessen: [String: Int64]
    private var abdruecke: [String: Abdruck]
    private var merkmale: [String: Data]
    /** Geprüfte Fotos: true heißt Dokument. */
    private var geprueft: [String: Bool]
    private var auswertung = 0

    init() {
        einstellungen = Ablage.lesen("einstellungen.plist", als: Einstellungen.self) ?? Einstellungen()
        schutz = Ablage.lesen("schutz.plist", als: Schutz.self) ?? Schutz()
        verlauf = Ablage.lesen("verlauf.plist", als: Verlauf.self) ?? Verlauf()
        groessen = Ablage.lesen("groessen.plist", als: [String: Int64].self) ?? [:]
        abdruecke = Ablage.lesen("abdruecke.plist", als: [String: Abdruck].self) ?? [:]
        merkmale = Ablage.lesen("merkmale.plist", als: [String: Data].self) ?? [:]
        geprueft = Ablage.lesen("geprueft.plist", als: [String: Bool].self) ?? [:]
    }

    func einstellungenGeaendert() {
        Ablage.schreiben("einstellungen.plist", einstellungen)
        auswerten()
    }

    func schutzGeaendert() {
        Ablage.schreiben("schutz.plist", schutz)
        auswerten()
    }

    func verlaufGeaendert() { Ablage.schreiben("verlauf.plist", verlauf) }

    var hatZugriff: Bool { status == .authorized || status == .limited }

    var papierkorb: [Medium] { medien.filter { $0.alben.contains(Alben.papierkorb) } }

    /** Empfehlungen der eingeschalteten Regeln, ohne doppelte Einträge. */
    var empfohlen: [Medium] {
        var gesehen = Set<String>()
        var liste: [Medium] = []
        for r in Regel.allCases where einstellungen.regel(r).an {
            for m in empfehlungen(r) where gesehen.insert(m.id).inserted { liste.append(m) }
        }
        return liste
    }

    func empfehlungen(_ r: Regel) -> [Medium] {
        r.vergleicht ? (gruppen[r] ?? []).flatMap(\.weg) : (treffer[r] ?? [])
    }

    // MARK: Laden und Auswerten

    func zugriffAnfragen() async {
        status = await Mediathek.zugriffAnfragen()
        if hatZugriff { await laden() }
    }

    func laden() async {
        status = Mediathek.status
        guard hatZugriff else { return }
        let bekannt = groessen
        let stand = await Task.detached(priority: .userInitiated) { Mediathek.laden(groessen: bekannt) }.value
        medien = stand.medien
        alben = stand.alben
        groessen = stand.groessen
        Ablage.schreiben("groessen.plist", groessen)
        auswerten()
    }

    /** Wendet die Regeln auf die geladenen Einträge an (im Hintergrund, die letzte Auswertung gewinnt). */
    func auswerten() {
        auswertung += 1
        let nummer = auswertung
        let medien = medien, einstellungen = einstellungen, schutz = schutz, abdruecke = abdruecke
        let merkmale = merkmale
        Task {
            let (t, g) = await Task.detached(priority: .userInitiated) { () -> ([Regel: [Medium]], [Regel: [Gruppe]]) in
                let jetzt = Date()
                var t: [Regel: [Medium]] = [:]
                var g: [Regel: [Gruppe]] = [:]
                for r in Regel.allCases where !r.vergleicht {
                    t[r] = Regeln.treffer(r, in: medien, einstellung: einstellungen.regel(r), jetzt: jetzt, schutz: schutz)
                }
                g[.aehnlich] = Aehnlich.gruppen(medien, abdruecke: abdruecke, schutz: schutz)
                g[.motiv] = Motiv.gruppen(
                    medien, merkmale: merkmale.mapValues(Packen.entpacken), schwelle: einstellungen.motivSchwelle, schutz: schutz
                )
                return (t, g)
            }.value
            guard nummer == self.auswertung else { return }
            self.treffer = t
            self.gruppen = g
        }
    }

    /** „Jetzt sortieren und prüfen“: neu laden, fehlende Abdrücke und Merkmale berechnen, eingeschaltete Sortierungen ausführen. */
    func pruefen() async {
        guard laeuft == nil else { return }
        laeuft = "Mediathek lesen"
        fortschritt = nil
        defer {
            laeuft = nil
            fortschritt = nil
        }
        await laden()

        if einstellungen.regel(.aehnlich).an {
            let offen = Aehnlich.kandidaten(medien).map(\.id).filter { abdruecke[$0] == nil }
            if !offen.isEmpty {
                laeuft = "Fotos vergleichen"
                let neu = await berechnen(offen) { Analyse.abdruck($0) }
                abdruecke.merge(neu) { $1 }
                Ablage.schreiben("abdruecke.plist", abdruecke)
            }
        }
        if einstellungen.regel(.motiv).an {
            let offen = Motiv.braucheMerkmale(medien).map(\.id).filter { merkmale[$0] == nil }
            if !offen.isEmpty {
                laeuft = "Motive erkennen"
                let neu = await berechnen(offen) { Analyse.merkmale($0).map(Packen.packen) }
                merkmale.merge(neu) { $1 }
                Ablage.schreiben("merkmale.plist", merkmale)
            }
        }
        if einstellungen.sortiert(.belege) {
            let offen = Belege.kandidaten(medien, geprueft: Set(geprueft.keys), jetzt: Date(), schutz: schutz)
                .prefix(300).map(\.id)
            if !offen.isEmpty {
                laeuft = "Belege erkennen"
                let neu = await berechnen(Array(offen)) { id in Analyse.text(id).map(Belege.istDokument) }
                geprueft.merge(neu) { $1 }
                Ablage.schreiben("geprueft.plist", geprueft)
            }
        }
        laeuft = "Sortieren"
        fortschritt = nil
        await sortieren()
        auswerten()
    }

    /** Rechnet [arbeit] für jede Kennung im Hintergrund und meldet den Fortschritt. Was nicht klappt (iCloud), fehlt im Ergebnis. */
    private func berechnen<T: Sendable>(_ ids: [String], _ arbeit: @escaping @Sendable (String) -> T?) async -> [String: T] {
        fortschritt = 0
        var ergebnis: [String: T] = [:]
        let stueck = 100
        var i = 0
        while i < ids.count {
            let teil = Array(ids[i..<min(i + stueck, ids.count)])
            let neu = await Task.detached(priority: .utility) { () -> [String: T] in
                var r: [String: T] = [:]
                for id in teil { autoreleasepool { if let w = arbeit(id) { r[id] = w } } }
                return r
            }.value
            ergebnis.merge(neu) { $1 }
            i += teil.count
            fortschritt = Double(i) / Double(ids.count)
        }
        return ergebnis
    }

    /** Führt die eingeschalteten Sortierungen aus: Einträge kommen nur in Alben, nichts wird verschoben. */
    func sortieren() async {
        var plaene: [Einsortieren] = []
        if einstellungen.sortiert(.screenshotsNachMonat) { plaene += Sortieren.screenshots(medien, jetzt: Date(), schutz: schutz) }
        if einstellungen.sortiert(.belege) {
            plaene += Sortieren.belege(medien, dokumente: Set(geprueft.filter(\.value).keys), schutz: schutz)
        }
        guard !plaene.isEmpty else { return }
        do {
            for plan in plaene {
                try await Mediathek.hinzufuegen(plan.ids, zu: plan.album)
                verlauf.neu(Eintrag(
                    datum: Date(), aktion: .einsortiert, text: "\(Format.anzahl(plan.ids.count, "Eintrag", "Einträge")) → „\(plan.album)“",
                    anzahl: plan.ids.count, album: plan.album, ids: plan.ids
                ))
            }
            let summe = plaene.reduce(0) { $0 + $1.ids.count }
            hinweis = Hinweis(text: "\(Format.anzahl(summe, "Eintrag", "Einträge")) in Alben einsortiert")
        } catch {
            hinweis = Hinweis(text: "Sortieren hat nicht geklappt: \(error.localizedDescription)")
        }
        await laden()
    }

    // MARK: Aktionen

    func inDenPapierkorb(_ auswahl: [Medium], _ was: String) async {
        let ids = auswahl.map(\.id)
        guard !ids.isEmpty else { return }
        do {
            try await Mediathek.hinzufuegen(ids, zu: Alben.papierkorb)
            let e = Eintrag(
                datum: Date(), aktion: .papierkorb, text: "\(was): \(Format.anzahl(ids.count, "Eintrag", "Einträge")) in den Papierkorb",
                anzahl: ids.count, bytes: Regeln.bytes(auswahl), album: Alben.papierkorb, ids: ids
            )
            verlauf.neu(e)
            hinweis = Hinweis(text: "\(Format.anzahl(ids.count, "Eintrag", "Einträge")) im Papierkorb", rueckgaengig: e.id)
        } catch {
            hinweis = Hinweis(text: "Das hat nicht geklappt: \(error.localizedDescription)")
        }
        await laden()
    }

    func zuruecklegen(_ auswahl: [Medium]) async {
        let ids = auswahl.map(\.id)
        do {
            try await Mediathek.entfernen(ids, aus: Alben.papierkorb)
            verlauf.neu(Eintrag(
                datum: Date(), aktion: .zurueckgelegt, text: "\(Format.anzahl(ids.count, "Eintrag", "Einträge")) zurückgelegt",
                anzahl: ids.count, bytes: Regeln.bytes(auswahl)
            ))
        } catch {
            hinweis = Hinweis(text: "Zurücklegen hat nicht geklappt: \(error.localizedDescription)")
        }
        await laden()
    }

    /** Leert den Papierkorb. iOS fragt selbst noch einmal nach. */
    func leeren() async {
        let auswahl = papierkorb
        guard !auswahl.isEmpty else { return }
        do {
            try await Mediathek.loeschen(auswahl.map(\.id))
            verlauf.neu(Eintrag(
                datum: Date(), aktion: .geloescht, text: "Papierkorb geleert: \(Format.anzahl(auswahl.count, "Eintrag", "Einträge"))",
                anzahl: auswahl.count, bytes: Regeln.bytes(auswahl)
            ))
            hinweis = Hinweis(text: "Gelöscht – liegt noch 30 Tage unter „Zuletzt gelöscht“ in Fotos")
        } catch {
            hinweis = Hinweis(text: error.localizedDescription)
        }
        await laden()
    }

    func zuruecknehmen(_ id: UUID) async {
        guard let e = verlauf.eintraege.first(where: { $0.id == id }), e.umkehrbar, let album = e.album else { return }
        do {
            try await Mediathek.entfernen(e.ids, aus: album)
            verlauf.zurueckgenommen(id, jetzt: Date())
            hinweis = Hinweis(text: "Zurückgenommen")
        } catch {
            hinweis = Hinweis(text: "Zurücknehmen hat nicht geklappt: \(error.localizedDescription)")
        }
        await laden()
    }

    /** Legt WhatsApp-Bilder ins Album „WhatsApp behalten“; dort empfiehlt sie keine Regel mehr. */
    func behalten(_ auswahl: [Medium]) async {
        do {
            try await Mediathek.hinzufuegen(auswahl.map(\.id), zu: Alben.whatsappBehalten)
            hinweis = Hinweis(text: "Im Album „\(Alben.whatsappBehalten)“")
        } catch {
            hinweis = Hinweis(text: "Das hat nicht geklappt: \(error.localizedDescription)")
        }
        await laden()
    }

    func schuetzen(_ m: Medium, _ an: Bool = true) {
        if an { schutz.medien.insert(m.id) } else { schutz.medien.remove(m.id) }
    }
}
