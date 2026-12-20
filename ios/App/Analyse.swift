import UIKit
import Vision
import KehrausKern

/** Bildauswertung auf dem Gerät: Abdruck für fast gleiche Fotos, Merkmale für gleiches Motiv, Texterkennung für Belege. */
enum Analyse {
    /** Bringt ein Bild aufrecht auf [b] × [h] Punkte (ohne Rücksicht auf das Seitenverhältnis). */
    private static func gerendert(_ bild: UIImage, _ b: Int, _ h: Int) -> CGImage? {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let groesse = CGSize(width: b, height: h)
        return UIGraphicsImageRenderer(size: groesse, format: format).image { _ in
            bild.draw(in: CGRect(origin: .zero, size: groesse))
        }.cgImage
    }

    /** Graustufen in [seite] × [seite], wie es die Android-App für den Abdruck nimmt. */
    static func grau(_ bild: UIImage) -> Grau? {
        let s = Aehnlich.seite
        guard let cg = gerendert(bild, s, s) else { return nil }
        var punkte = [UInt8](repeating: 0, count: s * s)
        let ok = punkte.withUnsafeMutableBytes { speicher -> Bool in
            guard let ctx = CGContext(
                data: speicher.baseAddress, width: s, height: s, bitsPerComponent: 8, bytesPerRow: s,
                space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue
            ) else { return false }
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: s, height: s))
            return true
        }
        return ok ? Grau(breite: s, hoehe: s, punkte: punkte.map(Int.init)) : nil
    }

    static func abdruck(_ id: String) -> Abdruck? {
        guard let bild = Mediathek.bildSofort(id, kante: 256), let g = grau(bild) else { return nil }
        return Aehnlich.abdruck(g)
    }

    /** Merkmale aus dem Bildmodell des iPhones (Vision Feature Print). */
    static func merkmale(_ id: String) -> [Float]? {
        guard let bild = Mediathek.bildSofort(id, kante: 360), let cg = gerendert(bild, Int(bild.size.width), Int(bild.size.height)) else {
            return nil
        }
        let anfrage = VNGenerateImageFeaturePrintRequest()
        do {
            try VNImageRequestHandler(cgImage: cg, options: [:]).perform([anfrage])
        } catch {
            return nil
        }
        guard let beobachtung = anfrage.results?.first else { return nil }
        let daten = beobachtung.data
        switch beobachtung.elementType {
        case .float:
            return daten.withUnsafeBytes { Array($0.bindMemory(to: Float.self).prefix(beobachtung.elementCount)) }
        case .double:
            return daten.withUnsafeBytes { $0.bindMemory(to: Double.self).prefix(beobachtung.elementCount).map(Float.init) }
        default:
            return nil
        }
    }

    /** Erkennt Text auf dem Foto; null, wenn das Bild nicht auf dem iPhone liegt. */
    static func text(_ id: String) -> String? {
        guard let bild = Mediathek.bildSofort(id, kante: 1600),
              let cg = gerendert(bild, Int(bild.size.width), Int(bild.size.height)) else { return nil }
        let anfrage = VNRecognizeTextRequest()
        anfrage.recognitionLevel = .accurate
        anfrage.recognitionLanguages = ["de-DE", "en-US"]
        anfrage.usesLanguageCorrection = false
        do {
            try VNImageRequestHandler(cgImage: cg, options: [:]).perform([anfrage])
        } catch {
            return nil
        }
        return (anfrage.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
    }
}

/** Merkmale platzsparend als Float16 ablegen. */
enum Packen {
    static func packen(_ v: [Float]) -> Data {
        v.map { Float16($0) }.withUnsafeBufferPointer { Data(buffer: $0) }
    }

    static func entpacken(_ d: Data) -> [Float] {
        d.withUnsafeBytes { Array($0.bindMemory(to: Float16.self)).map(Float.init) }
    }
}
