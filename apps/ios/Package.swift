// swift-tools-version: 6.0

import PackageDescription

let package = Package(
    name: "Shrovia",
    platforms: [
        .iOS(.v17),
    ],
    products: [
        // An xtool project should contain exactly one library product,
        // representing the main app.
        .library(
            name: "Shrovia",
            targets: ["Shrovia"]
        ),
    ],
    targets: [
        .target(
            name: "ShroviaCore"
        ),
        .target(
            name: "Shrovia",
            dependencies: ["ShroviaCore"]
        ),
        .testTarget(
            name: "ShroviaTests",
            dependencies: ["ShroviaCore"]
        ),
    ]
)
