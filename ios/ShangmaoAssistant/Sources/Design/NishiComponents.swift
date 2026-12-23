// Adapted from gulijushi-svg/nishi 410b5b0, MIT. See Nishi-LICENSE.txt.
import SwiftUI
#if canImport(UIKit)
import UIKit
#endif

public enum NishiTheme {
    public static let canvasBackground = Color(uiColor: .systemGroupedBackground)
    public static let cardBackground = Color(uiColor: .secondarySystemGroupedBackground)
    public static let secondarySurface = Color(uiColor: .tertiarySystemGroupedBackground)
    public static let hairline = Color(uiColor: .separator)

    public static let inkPrimary = Color(uiColor: .label)
    public static let inkSecondary = Color(uiColor: .secondaryLabel)
    public static let inkTertiary = Color(uiColor: .tertiaryLabel)

    public static let accentBlue = Color.accentColor
    public static let signalGreen = Color(uiColor: .systemGreen)
    public static let signalOrange = Color(uiColor: .systemOrange)
    public static let signalRed = Color(uiColor: .systemRed)
    public static let signalIndigo = Color(uiColor: .systemIndigo)
    public static let signalTeal = Color(uiColor: .systemTeal)
}

public struct NishiIconBadge: View {
    public let systemName: String
    public let tint: Color
    public var size: CGFloat = 34

    public init(systemName: String, tint: Color, size: CGFloat = 34) {
        self.systemName = systemName
        self.tint = tint
        self.size = size
    }

    public var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
                .fill(tint.opacity(0.14))
                .frame(width: size, height: size)
            Image(systemName: systemName)
                .font(.system(size: size * 0.46, weight: .semibold))
                .foregroundStyle(tint)
        }
        .accessibilityHidden(true)
    }
}

public struct NishiStatusPill: View {
    @Environment(\.colorSchemeContrast) private var contrast
    public let text: String
    public let tint: Color

    public init(text: String, tint: Color) {
        self.text = text
        self.tint = tint
    }

    public var body: some View {
        Text(text)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(contrast == .increased ? NishiTheme.inkPrimary : tint)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
