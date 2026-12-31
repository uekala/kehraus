// swift-tools-version:5.9
import PackageDescription

// Aufräum-Logik der iOS-App ohne Fotos-Framework: läuft und testet auch unter Linux.
let package = Package(
    name: "KehrausKern",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "KehrausKern", targets: ["KehrausKern"])],
    targets: [
        .target(name: "KehrausKern"),
        .testTarget(name: "KehrausKernTests", dependencies: ["KehrausKern"]),
    ]
)
