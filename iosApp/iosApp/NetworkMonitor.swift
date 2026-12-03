import Foundation
import Network
import ComposeApp

/// 监听 iOS 系统网络连通性变化并实时同步到共享 Kotlin 层，供离线缓存快速回退使用。
enum NetworkMonitor {
    private static let queue = DispatchQueue(label: "vip.mystery0.xhu.timetable.network")
    private static var monitor: NWPathMonitor?

    static func start() {
        guard monitor == nil else { return }
        let pathMonitor = NWPathMonitor()
        pathMonitor.pathUpdateHandler = { path in
            IosNetworkMonitor.shared.updateStatus(isOnline: path.status == .satisfied)
        }
        monitor = pathMonitor
        pathMonitor.start(queue: queue)
    }
}
