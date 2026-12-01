// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "CapgoCapacitorWifi",
    platforms: [.iOS(.v16)],
    products: [
        .library(
            name: "CapgoCapacitorWifi",
            targets: ["CapacitorWifiPlugin"])
    ],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor.git", from: "9.0.0")
    ],
    targets: [
        .target(
            name: "CapacitorWifiPlugin",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor")
            ],
            path: "ios/Sources/CapacitorWifiPlugin"
        ),
        .testTarget(
            name: "CapacitorWifiPluginTests",
            dependencies: ["CapacitorWifiPlugin"],
            path: "ios/Tests/CapacitorWifiPluginTests"
        )
    ]
)
