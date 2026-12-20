import Photos
import UIKit
import KehrausKern

/** Zugriff auf die Fotomediathek. Lädt nie etwas aus iCloud nach: Kehraus arbeitet nur mit dem, was auf dem iPhone liegt. */
enum Mediathek {
    struct Stand {
        let medien: [Medium]
        let alben: [String]
        let groessen: [String: Int64]
    }

    enum Fehler: LocalizedError {
        case abgebrochen
        case album(String)

        var errorDescription: String? {
            switch self {
            case .abgebrochen: return "Abgebrochen – es wurde nichts gelöscht."
            case .album(let name): return "Das Album „\(name)“ ließ sich nicht anlegen."
            }
        }
    }

    static var status: PHAuthorizationStatus { PHPhotoLibrary.authorizationStatus(for: .readWrite) }

    static func zugriffAnfragen() async -> PHAuthorizationStatus {
        await PHPhotoLibrary.requestAuthorization(for: .readWrite)
    }

    /** Liest alle Fotos und Videos samt Alben. [groessen] sind bekannte Dateigrößen, damit nur neue gemessen werden. */
    static func laden(groessen bekannt: [String: Int64]) -> Stand {
        var inAlben: [String: Set<String>] = [:]
        var albumNamen = Set<String>()
        let sammlungen = PHAssetCollection.fetchAssetCollections(with: .album, subtype: .any, options: nil)
        sammlungen.enumerateObjects { sammlung, _, _ in
            guard let name = sammlung.localizedTitle else { return }
            albumNamen.insert(name)
            let optionen = PHFetchOptions()
            optionen.includeAllBurstAssets = true
            PHAsset.fetchAssets(in: sammlung, options: optionen).enumerateObjects { asset, _, _ in
                inAlben[asset.localIdentifier, default: []].insert(name)
            }
        }

        var groessen: [String: Int64] = [:]
        var medien: [Medium] = []
        let optionen = PHFetchOptions()
        optionen.includeAllBurstAssets = true
        optionen.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: true)]
        PHAsset.fetchAssets(with: optionen).enumerateObjects { asset, _, _ in
            let art: Art
            switch asset.mediaType {
            case .image: art = asset.mediaSubtypes.contains(.photoScreenshot) ? .screenshot : .foto
            case .video: art = asset.mediaSubtypes.contains(.videoScreenRecording) ? .bildschirmaufnahme : .video
            default: return
            }
            let id = asset.localIdentifier
            let bytes = bekannt[id] ?? groesse(asset)
            groessen[id] = bytes
            let auswahl = asset.burstSelectionTypes.contains(.userPick) || asset.burstSelectionTypes.contains(.autoPick)
            medien.append(Medium(
                id: id, art: art, erstellt: asset.creationDate ?? .distantPast, bytes: bytes,
                breite: asset.pixelWidth, hoehe: asset.pixelHeight, favorit: asset.isFavorite,
                alben: inAlben[id] ?? [], serie: asset.burstIdentifier, serieAuswahl: auswahl
            ))
        }
        return Stand(medien: medien, alben: albumNamen.sorted(), groessen: groessen)
    }

    /** Summe aller Dateien eines Eintrags (bei Live Photos Foto und Video). */
    private static func groesse(_ asset: PHAsset) -> Int64 {
        PHAssetResource.assetResources(for: asset).reduce(Int64(0)) { summe, r in
            summe + ((r.value(forKey: "fileSize") as? NSNumber)?.int64Value ?? 0)
        }
    }

    private static func assets(_ ids: [String]) -> PHFetchResult<PHAsset> {
        let optionen = PHFetchOptions()
        optionen.includeAllBurstAssets = true
        return PHAsset.fetchAssets(withLocalIdentifiers: ids, options: optionen)
    }

    // MARK: Alben im Ordner „Kehraus“

    private static func ordner() async throws -> PHCollectionList {
        if let vorhanden: PHCollectionList = erste(PHCollectionList.fetchTopLevelUserCollections(with: nil), Alben.ordner) {
            return vorhanden
        }
        var platzhalter: String?
        try await PHPhotoLibrary.shared().performChanges {
            platzhalter = PHCollectionListChangeRequest.creationRequestForCollectionList(withTitle: Alben.ordner)
                .placeholderForCreatedCollectionList.localIdentifier
        }
        guard let id = platzhalter,
              let neu = PHCollectionList.fetchCollectionLists(withLocalIdentifiers: [id], options: nil).firstObject
        else { throw Fehler.album(Alben.ordner) }
        return neu
    }

    private static func album(_ name: String) async throws -> PHAssetCollection {
        let ordner = try await ordner()
        if let vorhanden: PHAssetCollection = erste(PHCollection.fetchCollections(in: ordner, options: nil), name) {
            return vorhanden
        }
        var platzhalter: String?
        try await PHPhotoLibrary.shared().performChanges {
            let anlegen = PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: name)
            let p = anlegen.placeholderForCreatedAssetCollection
            platzhalter = p.localIdentifier
            PHCollectionListChangeRequest(for: ordner)?.addChildCollections([p] as NSArray)
        }
        guard let id = platzhalter,
              let neu = PHAssetCollection.fetchAssetCollections(withLocalIdentifiers: [id], options: nil).firstObject
        else { throw Fehler.album(name) }
        return neu
    }

    /** Sucht ein Album mit [name] – erst im Ordner „Kehraus“, dann unter allen Alben. */
    private static func vorhandenesAlbum(_ name: String) -> PHAssetCollection? {
        var treffer: PHAssetCollection?
        PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: nil).enumerateObjects { c, _, stop in
            if c.localizedTitle == name {
                treffer = c
                stop.pointee = true
            }
        }
        return treffer
    }

    static func hinzufuegen(_ ids: [String], zu name: String) async throws {
        guard !ids.isEmpty else { return }
        let ziel = try await album(name)
        let auswahl = assets(ids)
        try await PHPhotoLibrary.shared().performChanges {
            PHAssetCollectionChangeRequest(for: ziel)?.addAssets(auswahl)
        }
    }

    static func entfernen(_ ids: [String], aus name: String) async throws {
        guard !ids.isEmpty, let ziel = vorhandenesAlbum(name) else { return }
        let auswahl = assets(ids)
        try await PHPhotoLibrary.shared().performChanges {
            PHAssetCollectionChangeRequest(for: ziel)?.removeAssets(auswahl)
        }
    }

    /** Löscht endgültig. iOS fragt selbst nach und legt alles 30 Tage unter „Zuletzt gelöscht“ ab. */
    static func loeschen(_ ids: [String]) async throws {
        guard !ids.isEmpty else { return }
        let auswahl = assets(ids)
        do {
            try await PHPhotoLibrary.shared().performChanges {
                PHAssetChangeRequest.deleteAssets(auswahl)
            }
        } catch let e as NSError where e.domain == PHPhotosErrorDomain && e.code == PHPhotosError.Code.userCancelled.rawValue {
            throw Fehler.abgebrochen
        }
    }

    // MARK: Bilder

    /** Bild eines Eintrags in etwa [kante] Punkten Kantenlänge; null, wenn es nur in iCloud liegt. */
    static func bild(_ id: String, kante: CGFloat, fuellen: Bool = false) async -> UIImage? {
        guard let asset = assets([id]).firstObject else { return nil }
        return await withCheckedContinuation { fortsetzung in
            let optionen = PHImageRequestOptions()
            optionen.deliveryMode = .highQualityFormat
            optionen.resizeMode = .fast
            optionen.isNetworkAccessAllowed = false
            PHImageManager.default().requestImage(
                for: asset, targetSize: CGSize(width: kante, height: kante),
                contentMode: fuellen ? .aspectFill : .aspectFit, options: optionen
            ) { bild, _ in fortsetzung.resume(returning: bild) }
        }
    }

    /** Wie [bild], aber blockierend – für die Analyse im Hintergrund. */
    static func bildSofort(_ id: String, kante: CGFloat) -> UIImage? {
        guard let asset = assets([id]).firstObject else { return nil }
        var ergebnis: UIImage?
        let optionen = PHImageRequestOptions()
        optionen.isSynchronous = true
        optionen.deliveryMode = .highQualityFormat
        optionen.resizeMode = .fast
        optionen.isNetworkAccessAllowed = false
        PHImageManager.default().requestImage(
            for: asset, targetSize: CGSize(width: kante, height: kante), contentMode: .aspectFit, options: optionen
        ) { bild, _ in ergebnis = bild }
        return ergebnis
    }
}

/** Die erste Sammlung mit diesem Titel und passendem Typ. */
private func erste<T: PHCollection>(_ sammlungen: PHFetchResult<PHCollection>, _ titel: String) -> T? {
    var treffer: T?
    sammlungen.enumerateObjects { c, _, stop in
        if c.localizedTitle == titel, let t = c as? T {
            treffer = t
            stop.pointee = true
        }
    }
    return treffer
}
