import SwiftUI
import KehrausKern

/** Fortschritt, solange etwas läuft. */
struct LaufZeile: View {
    @Environment(Modell.self) private var modell

    var body: some View {
        if let was = modell.laeuft {
            VStack(alignment: .leading, spacing: 6) {
                Text(was + " …").font(.subheadline)
                if let f = modell.fortschritt { ProgressView(value: f) } else { ProgressView().frame(maxWidth: .infinity, alignment: .leading) }
            }
        }
    }
}

struct UebersichtAnsicht: View {
    @Environment(Modell.self) private var modell
    @State private var fragen = false

    var body: some View {
        NavigationStack {
            List {
                if modell.status == .limited {
                    Section {
                        Text("Kehraus sieht nur die Fotos, die du freigegeben hast. Für alles: Einstellungen → Kehraus → Fotos → Voller Zugriff.")
                            .font(.footnote)
                    }
                }
                Section("Mediathek") {
                    let b = Belegung(modell.medien)
                    LabeledContent("Zusammen", value: Format.bytes(b.bytes))
                    ForEach(Art.allCases, id: \.self) { art in
                        if let n = b.nachArt[art] {
                            LabeledContent(art.titel, value: "\(n.anzahl) · \(Format.bytes(n.bytes))")
                        }
                    }
                }
                Section {
                    let aktiv = Regel.allCases.filter { modell.einstellungen.regel($0).an }
                    if aktiv.isEmpty {
                        Text("Noch keine Regel eingeschaltet. Unter „Regeln“ siehst du vorab, was jede treffen würde.")
                            .foregroundStyle(.secondary)
                    }
                    ForEach(aktiv) { r in
                        let e = modell.empfehlungen(r)
                        NavigationLink(value: r) {
                            LabeledContent(r.titel, value: e.isEmpty ? "nichts" : "\(e.count) · \(Format.bytes(Regeln.bytes(e)))")
                        }
                    }
                    let alle = modell.empfohlen
                    if !alle.isEmpty {
                        Button("Alles Empfohlene in den Papierkorb · \(Format.bytes(Regeln.bytes(alle)))", role: .destructive) { fragen = true }
                    }
                } header: {
                    Text("Empfehlungen")
                }
                Section {
                    LaufZeile()
                    Button("Jetzt sortieren und prüfen") { Task { await modell.pruefen() } }
                        .disabled(modell.laeuft != nil)
                } footer: {
                    Text("Liest die Mediathek neu, vergleicht neue Fotos und führt die eingeschalteten Sortierungen aus. Alles läuft auf dem iPhone, solange die App offen ist.")
                }
                Section {
                    NavigationLink("Verlauf") { VerlaufAnsicht() }
                    NavigationLink("Schutzliste") { SchutzAnsicht() }
                }
            }
            .navigationTitle("Kehraus")
            .navigationDestination(for: Regel.self) { RegelDetail(regel: $0) }
            .refreshable { await modell.laden() }
            .confirmationDialog("Alles Empfohlene in den Papierkorb?", isPresented: $fragen, titleVisibility: .visible) {
                Button("\(modell.empfohlen.count) Einträge in den Papierkorb", role: .destructive) {
                    Task { await modell.inDenPapierkorb(modell.empfohlen, "Alles Empfohlene") }
                }
            } message: {
                Text("Gelöscht wird nichts: Die Einträge kommen ins Album „Kehraus Papierkorb“, bis du ihn leerst.")
            }
        }
    }
}

struct RegelnAnsicht: View {
    @Environment(Modell.self) private var modell

    var body: some View {
        @Bindable var modell = modell
        NavigationStack {
            List {
                ForEach(Regel.allCases) { r in
                    Section {
                        Toggle(isOn: binding(r, \.an)) {
                            VStack(alignment: .leading) {
                                Text(r.titel)
                                Text(r.beschreibung).font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                        if r.hatFrist {
                            Stepper("Älter als \(modell.einstellungen.regel(r).tage) Tage", value: binding(r, \.tage), in: 1...3650, step: r == .grosseVideos ? 30 : 7)
                        }
                        if r == .grosseVideos {
                            Stepper("Ab \(modell.einstellungen.regel(r).mindestMB) MB", value: binding(r, \.mindestMB), in: 50...5000, step: 50)
                        }
                        if r == .motiv {
                            VStack(alignment: .leading) {
                                Text("Ähnlichkeit ab \(Int((modell.einstellungen.motivSchwelle * 100).rounded())) %")
                                Slider(value: $modell.einstellungen.motivSchwelle, in: 0.7...0.97, step: 0.01)
                            }
                        }
                        NavigationLink(value: r) { vorschau(r) }
                    }
                }
            }
            .navigationTitle("Regeln")
            .navigationDestination(for: Regel.self) { RegelDetail(regel: $0) }
        }
    }

    @ViewBuilder private func vorschau(_ r: Regel) -> some View {
        let e = modell.empfehlungen(r)
        if r.vergleicht && modell.gruppen[r]?.isEmpty != false && !modell.einstellungen.regel(r).an {
            Text("Einschalten und „Jetzt sortieren und prüfen“ antippen").foregroundStyle(.secondary)
        } else {
            Text("Vorschau: \(Format.anzahl(e.count, "Eintrag", "Einträge")) · \(Format.bytes(Regeln.bytes(e)))")
        }
    }

    private func binding<T>(_ r: Regel, _ pfad: WritableKeyPath<RegelEinstellung, T>) -> Binding<T> {
        Binding(
            get: { modell.einstellungen.regel(r)[keyPath: pfad] },
            set: { neu in
                var e = modell.einstellungen.regel(r)
                e[keyPath: pfad] = neu
                modell.einstellungen.regeln[r] = e
            }
        )
    }
}

struct RegelDetail: View {
    @Environment(Modell.self) private var modell
    let regel: Regel
    @State private var fragen = false

    var body: some View {
        let e = modell.empfehlungen(regel)
        Group {
            if e.isEmpty {
                ContentUnavailableView("Nichts gefunden", systemImage: "checkmark.circle", description: Text("Diese Regel trifft gerade keine Einträge."))
            } else if regel.vergleicht {
                List { GruppenListe(gruppen: modell.gruppen[regel] ?? [], was: regel.titel) }
            } else {
                ScrollView { Raster(medien: e, behalten: regel == .whatsapp) }
            }
        }
        .navigationTitle(regel.titel)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !e.isEmpty {
                Button("Alle in den Papierkorb", role: .destructive) { fragen = true }
            }
        }
        .confirmationDialog("\(Format.anzahl(e.count, "Eintrag", "Einträge")) in den Papierkorb?", isPresented: $fragen, titleVisibility: .visible) {
            Button("In den Papierkorb · \(Format.bytes(Regeln.bytes(e)))", role: .destructive) {
                Task { await modell.inDenPapierkorb(e, regel.titel) }
            }
        } message: {
            Text(regel.vergleicht ? "Aus jeder Gruppe bleibt das grün markierte Foto." : "Antippen eines Bildes zeigt es groß; dort lässt es sich schützen.")
        }
    }
}

struct SortierenAnsicht: View {
    @Environment(Modell.self) private var modell

    var body: some View {
        NavigationStack {
            List {
                ForEach(Sortierung.allCases) { s in
                    Toggle(isOn: Binding(
                        get: { modell.einstellungen.sortiert(s) },
                        set: { modell.einstellungen.sortierungen[s] = $0 }
                    )) {
                        VStack(alignment: .leading) {
                            Text(s.titel)
                            Text(s.beschreibung).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                }
                Section {
                    LaufZeile()
                    Button("Jetzt sortieren und prüfen") { Task { await modell.pruefen() } }
                        .disabled(modell.laeuft != nil)
                } footer: {
                    Text("Sortieren legt Einträge nur in Alben im Ordner „Kehraus“ – sie bleiben auch in „Alle Fotos“. Jede Sortierung lässt sich zurücknehmen. Die Texterkennung schafft pro Lauf bis zu 300 Fotos.")
                }
                let zuletzt = modell.verlauf.eintraege.filter { $0.aktion == .einsortiert && $0.umkehrbar }.prefix(20)
                if !zuletzt.isEmpty {
                    Section("Zuletzt einsortiert") {
                        ForEach(Array(zuletzt)) { e in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(e.text)
                                    Text(e.datum.formatted(date: .abbreviated, time: .shortened)).font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Button("Zurücknehmen") { Task { await modell.zuruecknehmen(e.id) } }.buttonStyle(.borderless)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Sortieren")
        }
    }
}

struct PapierkorbAnsicht: View {
    @Environment(Modell.self) private var modell
    @State private var leeren = false

    var body: some View {
        let korb = modell.papierkorb
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Was du bestätigst, liegt im Album „Kehraus Papierkorb“ und wird nicht gelöscht, bis du den Papierkorb leerst. Antippen zeigt ein Bild groß.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .padding(.horizontal)
                    if korb.isEmpty {
                        ContentUnavailableView("Papierkorb ist leer", systemImage: "trash")
                    } else {
                        Text("\(Format.anzahl(korb.count, "Eintrag", "Einträge")) · \(Format.bytes(Regeln.bytes(korb)))")
                            .font(.headline)
                            .padding(.horizontal)
                        Raster(medien: korb)
                    }
                }
            }
            .navigationTitle("Papierkorb")
            .toolbar {
                if !korb.isEmpty {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Alle zurücklegen") { Task { await modell.zuruecklegen(korb) } }
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Leeren", role: .destructive) { leeren = true }
                    }
                }
            }
            .confirmationDialog("Papierkorb leeren?", isPresented: $leeren, titleVisibility: .visible) {
                Button("\(Format.anzahl(korb.count, "Eintrag", "Einträge")) löschen", role: .destructive) {
                    Task { await modell.leeren() }
                }
            } message: {
                Text("iOS fragt danach noch einmal. Gelöschtes liegt dann 30 Tage unter „Zuletzt gelöscht“ in der Fotos-App, danach ist es weg.")
            }
        }
    }
}

struct VerlaufAnsicht: View {
    @Environment(Modell.self) private var modell

    var body: some View {
        List {
            if modell.verlauf.eintraege.isEmpty { Text("Noch nichts passiert.").foregroundStyle(.secondary) }
            ForEach(modell.verlauf.eintraege) { e in
                VStack(alignment: .leading, spacing: 2) {
                    Text(e.text)
                    Text(e.datum.formatted(date: .abbreviated, time: .shortened) + (e.bytes > 0 ? " · " + Format.bytes(e.bytes) : ""))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .swipeActions {
                    if e.umkehrbar {
                        Button("Zurücknehmen") { Task { await modell.zuruecknehmen(e.id) } }
                    }
                }
            }
        }
        .navigationTitle("Verlauf")
    }
}

struct SchutzAnsicht: View {
    @Environment(Modell.self) private var modell

    var body: some View {
        List {
            Section {
                ForEach(modell.alben.filter { !Alben.eigenes($0) }, id: \.self) { name in
                    Toggle(name, isOn: Binding(
                        get: { modell.schutz.alben.contains(name) },
                        set: { an in
                            if an { modell.schutz.alben.insert(name) } else { modell.schutz.alben.remove(name) }
                        }
                    ))
                }
            } header: {
                Text("Geschützte Alben")
            } footer: {
                Text("Was in einem geschützten Album liegt, empfiehlt keine Regel und sortiert keine Sortierung. Favoriten sind immer geschützt.")
            }
            let einzeln = modell.medien.filter { modell.schutz.medien.contains($0.id) }
            if !einzeln.isEmpty {
                Section("Einzeln geschützt") {
                    Raster(medien: einzeln)
                }
            }
        }
        .navigationTitle("Schutzliste")
    }
}
