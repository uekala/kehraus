import SwiftUI
import KehrausKern

@main
struct KehrausApp: App {
    @State private var modell = Modell()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            Hauptansicht()
                .environment(modell)
                .task { await modell.laden() }
                .onChange(of: phase) { _, neu in
                    if neu == .active { Task { await modell.laden() } }
                }
                .onChange(of: modell.einstellungen) { _, _ in modell.einstellungenGeaendert() }
                .onChange(of: modell.schutz) { _, _ in modell.schutzGeaendert() }
                .onChange(of: modell.verlauf) { _, _ in modell.verlaufGeaendert() }
        }
    }
}

struct Hauptansicht: View {
    @Environment(Modell.self) private var modell

    var body: some View {
        Group {
            if modell.hatZugriff {
                TabView {
                    UebersichtAnsicht().tabItem { Label("Übersicht", systemImage: "house") }
                    RegelnAnsicht().tabItem { Label("Regeln", systemImage: "list.bullet") }
                    SortierenAnsicht().tabItem { Label("Sortieren", systemImage: "folder") }
                    PapierkorbAnsicht()
                        .tabItem { Label("Papierkorb", systemImage: "trash") }
                        .badge(modell.papierkorb.count)
                }
            } else {
                ZugriffAnsicht()
            }
        }
        .safeAreaInset(edge: .bottom) {
            if let h = modell.hinweis {
                HinweisLeiste(hinweis: h).padding(.bottom, 56)
            }
        }
        .animation(.default, value: modell.hinweis)
    }
}

struct HinweisLeiste: View {
    @Environment(Modell.self) private var modell
    let hinweis: Hinweis

    var body: some View {
        HStack {
            Text(hinweis.text).font(.subheadline)
            Spacer()
            if let id = hinweis.rueckgaengig {
                Button("Rückgängig") {
                    modell.hinweis = nil
                    Task { await modell.zuruecknehmen(id) }
                }
                .bold()
            }
        }
        .padding()
        .background(.thinMaterial, in: RoundedRectangle(cornerRadius: 14))
        .padding(.horizontal)
        .task(id: hinweis.id) {
            try? await Task.sleep(for: .seconds(6))
            if modell.hinweis?.id == hinweis.id { modell.hinweis = nil }
        }
    }
}

struct ZugriffAnsicht: View {
    @Environment(Modell.self) private var modell
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(spacing: 20) {
            Image(systemName: "photo.on.rectangle.angled").font(.system(size: 56)).foregroundStyle(.tint)
            Text("Kehraus").font(.largeTitle.bold())
            Text("Kehraus räumt die Fotomediathek auf: Screenshots, große Videos, WhatsApp-Bilder, doppelte Fotos und Belege. Es empfiehlt nur – in den Papierkorb kommt erst, was du bestätigst, und alles bleibt auf dem iPhone.")
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            if modell.status == .notDetermined {
                Button("Zugriff erlauben") { Task { await modell.zugriffAnfragen() } }
                    .buttonStyle(.borderedProminent)
            } else {
                Text("Kehraus braucht Zugriff auf alle Fotos.").bold()
                Button("Einstellungen öffnen") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                }
                .buttonStyle(.borderedProminent)
            }
        }
        .padding(32)
    }
}
