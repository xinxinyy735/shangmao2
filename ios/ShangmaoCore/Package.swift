// swift-tools-version:5.7
import PackageDescription

let package = Package(
    name: "ShangmaoCore",
    platforms: [.iOS(.v15)],
    products: [
        .library(name: "ShangmaoCore", targets: ["ShangmaoCore"])
    ],
    targets: [
        .target(name: "ShangmaoCore", path: "Sources/ShangmaoCore"),
        .testTarget(name:"ShangmaoCoreTests", dependencies:["ShangmaoCore"])
    ]
)
