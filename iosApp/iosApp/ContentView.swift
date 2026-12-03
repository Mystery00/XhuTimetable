import Combine
import UIKit
import SwiftUI
import ComposeApp

/// 将应用内深浅色与页面底色同步到 iOS 宿主视图与主窗口，避免系统日间、应用深色时出现白底闪烁与状态栏反色；
/// 仅作用于承载 ComposeView 的主窗口，避免误改 UITextEffectsWindow 等顶层透明覆盖窗口导致整屏遮挡。
final class NativeSystemAppearanceHandler: NSObject, ObservableObject, IosSystemAppearanceHandler {
    static let shared = NativeSystemAppearanceHandler()

    @Published private(set) var colorScheme: ColorScheme?
    @Published private(set) var backgroundColor: Color?

    private weak var hostViewController: UIViewController?
    private var lastOverrideMode: Int32?
    private var lastBackgroundArgb: Int32?
    private var currentUiBackgroundColor: UIColor?

    static func register() {
        IosSystemAppearanceRegistry.shared.handler = shared
    }

    func attach(viewController: UIViewController) {
        hostViewController = viewController
        reapplyWindowBackground()
    }

    func reapplyWindowBackground() {
        guard let bgColor = currentUiBackgroundColor else { return }
        applyWindowBackground(bgColor)
    }

    func applyAppearance(overrideMode: Int32, backgroundColorArgb: Int32) {
        if lastOverrideMode == overrideMode && lastBackgroundArgb == backgroundColorArgb {
            return
        }
        lastOverrideMode = overrideMode
        lastBackgroundArgb = backgroundColorArgb

        let targetColorScheme: ColorScheme?
        switch overrideMode {
        case 1:
            targetColorScheme = .dark
        case 2:
            targetColorScheme = .light
        default:
            targetColorScheme = nil
        }

        let raw = UInt32(bitPattern: backgroundColorArgb)
        let alpha = Double((raw >> 24) & 0xFF) / 255.0
        let red = Double((raw >> 16) & 0xFF) / 255.0
        let green = Double((raw >> 8) & 0xFF) / 255.0
        let blue = Double(raw & 0xFF) / 255.0
        let swiftUiColor = Color(.sRGB, red: red, green: green, blue: blue, opacity: alpha)
        let uiColor = UIColor(
            red: CGFloat(red),
            green: CGFloat(green),
            blue: CGFloat(blue),
            alpha: CGFloat(alpha)
        )

        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            if self.colorScheme != targetColorScheme {
                self.colorScheme = targetColorScheme
            }
            self.backgroundColor = swiftUiColor
            self.currentUiBackgroundColor = uiColor
            self.applyWindowBackground(uiColor)
        }
    }

    private func applyWindowBackground(_ color: UIColor) {
        guard let window = hostViewController?.viewIfLoaded?.window,
              window.windowLevel == .normal else {
            return
        }
        if window.backgroundColor != color {
            window.backgroundColor = color
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let controller = MainViewControllerKt.MainViewController()
        NativeSystemAppearanceHandler.shared.attach(viewController: controller)
        return controller
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        NativeSystemAppearanceHandler.shared.attach(viewController: uiViewController)
    }
}

struct ContentView: View {
    @ObservedObject private var appearance = NativeSystemAppearanceHandler.shared

    var body: some View {
        ZStack {
            if let backgroundColor = appearance.backgroundColor {
                backgroundColor
                    .ignoresSafeArea()
            }
            ComposeView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .ignoresSafeArea(edges: .all)
                .ignoresSafeArea(.keyboard) // Compose has own keyboard handler
        }
        .preferredColorScheme(appearance.colorScheme)
        .onAppear {
            appearance.reapplyWindowBackground()
        }
    }
}
