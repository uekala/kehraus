import SwiftUI
import KehrausKern

/** Vorschaubild eines Eintrags, quadratisch beschnitten. */
struct Vorschaubild: View {
    let medium: Medium
    var kante: CGFloat = 110
    @State private var bild: UIImage?

    var body: some View {
        Color(.secondarySystemBackground)
            .aspectRatio(1, contentMode: .fit)
            .overlay {
                if let bild {
                    Image(uiImage: bild).resizable().scaledToFill()
                } else {
                    Image(systemName: medium.art == .video || medium.art == .bildschirmaufnahme ? "video" : "photo")
                        .foregroundStyle(.tertiary)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                if medium.bytes > 0 {
                    Text(Format.bytes(medium.bytes))
                        .font(.caption2.bold())
                        .padding(.horizontal, 4)
                        .background(.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 4))
                        .foregroundStyle(.white)
                        .padding(3)
                }
            }
            .clipped()
            .task(id: medium.id) {
                bild = await Mediathek.bild(medium.id, kante: kante * UIScreen.main.scale, fuellen: true)
            }
    }
}

/** Raster aus Vorschaubildern; Antippen öffnet die Einzelansicht. */
struct Raster: View {
    let medien: [Medium]
    var behalten: Bool = false
    @State private var auswahl: Medium?

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 2)], spacing: 2) {
            ForEach(medien) { m in
                Vorschaubild(medium: m)
                    .onTapGesture { auswahl = m }
            }
        }
        .sheet(item: $auswahl) { m in EinzelAnsicht(medium: m, behalten: behalten) }
    }
}

/** Ein Eintrag groß, mit Schützen, Behalten und Papierkorb. */
struct EinzelAnsicht: View {
    @Environment(Modell.self) private var modell
    @Environment(\.dismiss) private var dismiss
    let medium: Medium
    var behalten: Bool = false
    @State private var bild: UIImage?

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Group {
                    if let bild {
                        Image(uiImage: bild).resizable().scaledToFit()
                    } else {
                        ProgressView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                Text("\(medium.art.titel.dropLast()) · \(medium.erstellt.formatted(date: .abbreviated, time: .shortened)) · \(Format.bytes(medium.bytes))")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                let geschuetzt = modell.schutz.deckt(medium)
                HStack {
                    Button(geschuetzt ? "Nicht mehr schützen" : "Schützen", systemImage: geschuetzt ? "lock.open" : "lock") {
                        modell.schuetzen(medium, !geschuetzt)
                        dismiss()
                    }
                    .disabled(medium.favorit)
                    if behalten {
                        Button("Behalten", systemImage: "heart") {
                            Task { await modell.behalten([medium]) }
                            dismiss()
                        }
                    }
                    if !medium.alben.contains(Alben.papierkorb) {
                        Button("Papierkorb", systemImage: "trash", role: .destructive) {
                            Task { await modell.inDenPapierkorb([medium], "Einzeln") }
                            dismiss()
                        }
                    }
                }
                .buttonStyle(.bordered)
                if medium.favorit {
                    Text("Favoriten fasst Kehraus nie an.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            .padding()
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Fertig") { dismiss() } } }
            .task { bild = await Mediathek.bild(medium.id, kante: 1200) }
        }
    }
}

/** Gruppen ähnlicher Fotos: das erste bleibt (grün markiert), der Rest kann in den Papierkorb. */
struct GruppenListe: View {
    @Environment(Modell.self) private var modell
    let gruppen: [Gruppe]
    let was: String
    @State private var auswahl: Medium?

    var body: some View {
        ForEach(gruppen) { g in
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 4) {
                        ForEach([g.behalten] + g.weg) { m in
                            Vorschaubild(medium: m, kante: 90)
                                .frame(width: 90)
                                .overlay {
                                    if m.id == g.behalten.id {
                                        RoundedRectangle(cornerRadius: 2).stroke(.green, lineWidth: 3)
                                    }
                                }
                                .overlay(alignment: .topLeading) {
                                    if m.id == g.behalten.id {
                                        Text("bleibt").font(.caption2.bold()).padding(3)
                                            .background(.green, in: RoundedRectangle(cornerRadius: 3)).foregroundStyle(.white).padding(3)
                                    }
                                }
                                .onTapGesture { auswahl = m }
                        }
                    }
                }
                Button("\(Format.anzahl(g.weg.count, "Foto", "Fotos")) in den Papierkorb · \(Format.bytes(g.bytes))") {
                    Task { await modell.inDenPapierkorb(g.weg, was) }
                }
            }
        }
        .sheet(item: $auswahl) { m in EinzelAnsicht(medium: m) }
    }
}
