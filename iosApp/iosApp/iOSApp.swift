import Foundation
import SwiftUI
import ComposeApp

private var previousUncaughtExceptionHandler: (@convention(c) (NSException) -> Void)?

private func installNativeExceptionHandler() {
    previousUncaughtExceptionHandler = NSGetUncaughtExceptionHandler()
    NSSetUncaughtExceptionHandler { exception in
        IosCrashHandlerKt.recordNativeCrash(
            name: exception.name.rawValue,
            reason: exception.reason,
            callStack: exception.callStackSymbols
        )
        previousUncaughtExceptionHandler?(exception)
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    @Environment(\.scenePhase) private var scenePhase

    init() {
        HelperKt.callAppInit()
        IosCrashHandlerKt.installIosCrashHandler()
        installNativeExceptionHandler()
        NetworkMonitor.start()
        NativeCalendarBridge.register()
        NativeGlassBottomBarFactory.register()
        NativeSystemAppearanceHandler.register()
    }
    var body: some Scene {
        WindowGroup {
            ContentView()
                .onAppear { WidgetSync.start() }
                .onChange(of: scenePhase) { phase in
                    if phase == .active {
                        WidgetSync.start()
                    } else if phase == .background {
                        IosCrashHandlerKt.flushDiagnosticLogs()
                    }
                }
        }
    }
}
