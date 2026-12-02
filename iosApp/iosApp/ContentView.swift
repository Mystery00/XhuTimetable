import UIKit
import SwiftUI
import ComposeApp

/// 将应用内深浅色与页面底色同步到 iOS 宿主窗口，避免系统日间、应用深色时出现白底闪烁与状态栏反色
final class NativeSystemAppearanceHandler: NSObject, IosSystemAppearanceHandler {
    private var lastIsDark: Bool?
    private var lastBackgroundArgb: Int32?

    static func register() {
        IosSystemAppearanceRegistry.shared.handler = NativeSystemAppearanceHandler()
    }

    func applyAppearance(isDark: Bool, backgroundColorArgb: Int32) {
        if lastIsDark == isDark && lastBackgroundArgb == backgroundColorArgb {
            return
        }
        lastIsDark = isDark
        lastBackgroundArgb = backgroundColorArgb

        let style: UIUserInterfaceStyle = isDark ? .dark : .light
        let raw = UInt32(bitPattern: backgroundColorArgb)
        let alpha = CGFloat((raw >> 24) & 0xFF) / 255.0
        let red = CGFloat((raw >> 16) & 0xFF) / 255.0
        let green = CGFloat((raw >> 8) & 0xFF) / 255.0
        let blue = CGFloat(raw & 0xFF) / 255.0
        let bgColor = UIColor(red: red, green: green, blue: blue, alpha: alpha)

        DispatchQueue.main.async {
            for scene in UIApplication.shared.connectedScenes {
                guard let windowScene = scene as? UIWindowScene else { continue }
                for window in windowScene.windows {
                    if window.overrideUserInterfaceStyle != style {
                        window.overrideUserInterfaceStyle = style
                    }
                    window.backgroundColor = bgColor
                    window.rootViewController?.view.backgroundColor = bgColor
                }
            }
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
    }
}

struct ContentView: View {
    var body: some View {
        ComposeView()
            .ignoresSafeArea(edges: .all)
            .ignoresSafeArea(.keyboard) // Compose has own keyboard handler
    }
}
