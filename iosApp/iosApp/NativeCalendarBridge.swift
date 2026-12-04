import EventKit
import Foundation
import UIKit
import ComposeApp

/// 使用 iOS 原生 EventKit 实现课表日历的权限申请、导出、查询与删除。
final class NativeCalendarBridge: NSObject, IosCalendarBridge {
    private static let metadataKey = "XhuCalendarExportMetadata"
    private let eventStore = EKEventStore()
    private let storeLock = NSLock()
    private let metadataLock = NSLock()

    static func register() {
        IosCalendarBridgeRegistry.shared.bridge = NativeCalendarBridge()
    }

    func permissionStatus() -> Int32 {
        let status = EKEventStore.authorizationStatus(for: .event)
        if #available(iOS 17.0, *) {
            switch status {
            case .fullAccess:
                return 1
            case .notDetermined:
                return 0
            default:
                return 2
            }
        } else {
            switch status {
            case .authorized:
                return 1
            case .notDetermined:
                return 0
            default:
                return 2
            }
        }
    }

    func requestPermission(onResult: @escaping (KotlinBoolean) -> Void) {
        if #available(iOS 17.0, *) {
            eventStore.requestFullAccessToEvents { granted, _ in
                DispatchQueue.main.async {
                    onResult(KotlinBoolean(bool: granted))
                }
            }
        } else {
            eventStore.requestAccess(to: .event) { granted, _ in
                DispatchQueue.main.async {
                    onResult(KotlinBoolean(bool: granted))
                }
            }
        }
    }

    func openAppSettings() {
        DispatchQueue.main.async {
            guard let url = URL(string: UIApplication.openSettingsURLString),
                  UIApplication.shared.canOpenURL(url) else {
                return
            }
            UIApplication.shared.open(url, options: [:], completionHandler: nil)
        }
    }

    func listCalendars(appName: String) -> [IosCalendarAccountItem] {
        storeLock.lock()
        defer { storeLock.unlock() }

        eventStore.reset()
        var metadata = loadMetadata()
        let suffix = "@\(appName)"
        let calendars = eventStore.calendars(for: .event)
        let existingIds = Set(calendars.map { $0.calendarIdentifier })

        // 清理已被用户在系统日历中手动删除的元数据记录
        let staleIds = metadata.keys.filter { !existingIds.contains($0) }
        if !staleIds.isEmpty {
            staleIds.forEach { metadata.removeValue(forKey: $0) }
            saveMetadata(metadata)
        }

        let now = Date()
        let start = Calendar.current.date(byAdding: .year, value: -1, to: now) ?? now.addingTimeInterval(-365 * 86400)
        let end = Calendar.current.date(byAdding: .year, value: 2, to: now) ?? now.addingTimeInterval(730 * 86400)

        var results: [IosCalendarAccountItem] = []
        for calendar in calendars {
            let meta = metadata[calendar.calendarIdentifier]
            guard meta != nil || calendar.title.hasSuffix(suffix) else {
                continue
            }
            let predicate = eventStore.predicateForEvents(withStart: start, end: end, calendars: [calendar])
            let eventCount = eventStore.events(matching: predicate).count
            let studentId = meta?["studentId"] ?? ""
            let studentName = meta?["studentName"] ?? parseStudentName(from: calendar.title, suffix: suffix)
            let accountName = meta?["accountName"] ?? calendar.title
            let colorArgb = colorArgbFrom(cgColor: calendar.cgColor)
            results.append(
                IosCalendarAccountItem(
                    calendarId: calendar.calendarIdentifier,
                    accountName: accountName,
                    displayName: calendar.title,
                    studentId: studentId,
                    studentName: studentName,
                    eventCount: Int32(eventCount),
                    colorArgb: colorArgb
                )
            )
        }
        return results
    }

    func findExistingCalendarTitle(accountName: String, displayName: String) -> String? {
        guard permissionStatus() == 1 else {
            return nil
        }
        storeLock.lock()
        defer { storeLock.unlock() }

        eventStore.reset()
        let metadata = loadMetadata()
        let existing = eventStore.calendars(for: .event).first { calendar in
            let meta = metadata[calendar.calendarIdentifier]
            return meta?["accountName"] == accountName || calendar.title == displayName
        }
        return existing?.title
    }

    func exportEvents(
        appName: String,
        accountName: String,
        displayName: String,
        studentId: String,
        studentName: String,
        colorArgb: Int32,
        events: [IosCalendarEventPayload]
    ) -> String? {
        guard permissionStatus() == 1 else {
            return "未获得系统日历完全访问权限，请先授权"
        }
        storeLock.lock()
        defer { storeLock.unlock() }

        eventStore.reset()
        var metadata = loadMetadata()

        // 若已存在同账号/同名的导出日历，先移除重建，确保重复导出不产生重复日程
        let existingCalendars = eventStore.calendars(for: .event).filter { calendar in
            let meta = metadata[calendar.calendarIdentifier]
            return meta?["accountName"] == accountName || calendar.title == displayName
        }
        for existing in existingCalendars {
            do {
                try eventStore.removeCalendar(existing, commit: true)
                metadata.removeValue(forKey: existing.calendarIdentifier)
            } catch {
                return "清理旧课表日历失败：\(error.localizedDescription)"
            }
        }

        let candidateSources = preferredCalendarSources()
        guard !candidateSources.isEmpty else {
            return "未找到可用的系统日历账户，请先在系统日历中启用本地或 iCloud 日历"
        }

        let targetColor = uiColorFrom(argb: colorArgb).cgColor
        var createdCalendar: EKCalendar?
        var lastSaveError: Error?
        for source in candidateSources {
            let candidate = EKCalendar(for: .event, eventStore: eventStore)
            candidate.title = displayName
            candidate.source = source
            candidate.cgColor = targetColor
            do {
                try eventStore.saveCalendar(candidate, commit: true)
                createdCalendar = candidate
                break
            } catch {
                lastSaveError = error
            }
        }
        guard let calendar = createdCalendar else {
            let detail = lastSaveError?.localizedDescription ?? "未知错误"
            return "创建系统日历失败：\(detail)"
        }

        metadata[calendar.calendarIdentifier] = [
            "accountName": accountName,
            "studentId": studentId,
            "studentName": studentName,
        ]
        saveMetadata(metadata)

        do {
            for item in events {
                let ekEvent = EKEvent(eventStore: eventStore)
                ekEvent.calendar = calendar
                ekEvent.title = item.title
                let startDate = Date(timeIntervalSince1970: Double(item.startMillis) / 1000.0)
                let rawEndDate = Date(timeIntervalSince1970: Double(item.endMillis) / 1000.0)
                ekEvent.startDate = startDate
                ekEvent.endDate = max(startDate, rawEndDate)
                ekEvent.isAllDay = item.allDay
                if !item.location.isEmpty {
                    ekEvent.location = item.location
                }
                if !item.notes.isEmpty {
                    ekEvent.notes = item.notes
                }
                for minutes in item.reminderMinutes {
                    let offset = -Double(minutes.intValue) * 60.0
                    ekEvent.addAlarm(EKAlarm(relativeOffset: offset))
                }
                try eventStore.save(ekEvent, span: .thisEvent, commit: false)
            }
            if !events.isEmpty {
                try eventStore.commit()
            }
            return nil
        } catch {
            return "写入日历日程失败：\(error.localizedDescription)"
        }
    }

    func deleteCalendar(calendarId: String) -> String? {
        guard permissionStatus() == 1 else {
            return "未获得系统日历完全访问权限，请先授权"
        }
        storeLock.lock()
        defer { storeLock.unlock() }

        eventStore.reset()
        var metadata = loadMetadata()
        guard let calendar = eventStore.calendar(withIdentifier: calendarId) else {
            metadata.removeValue(forKey: calendarId)
            saveMetadata(metadata)
            return nil
        }
        do {
            try eventStore.removeCalendar(calendar, commit: true)
            metadata.removeValue(forKey: calendarId)
            saveMetadata(metadata)
            return nil
        } catch {
            return "删除日历失败：\(error.localizedDescription)"
        }
    }

    private func preferredCalendarSources() -> [EKSource] {
        var ordered: [EKSource] = []
        var seenIds = Set<String>()
        func appendIfEligible(_ source: EKSource?) {
            guard let source = source, isWritableSource(source) else { return }
            if seenIds.insert(source.sourceIdentifier).inserted {
                ordered.append(source)
            }
        }
        appendIfEligible(eventStore.defaultCalendarForNewEvents?.source)
        for source in eventStore.sources where source.sourceType == .calDAV {
            appendIfEligible(source)
        }
        for source in eventStore.sources where source.sourceType == .local {
            appendIfEligible(source)
        }
        for source in eventStore.sources {
            appendIfEligible(source)
        }
        return ordered
    }

    private func isWritableSource(_ source: EKSource) -> Bool {
        switch source.sourceType {
        case .local, .calDAV, .exchange, .mobileMe:
            return true
        default:
            return false
        }
    }

    private func parseStudentName(from title: String, suffix: String) -> String {
        guard title.hasSuffix(suffix) else { return title }
        let trimmed = String(title.dropLast(suffix.count))
        if let parenIndex = trimmed.lastIndex(of: "(") {
            return String(trimmed[..<parenIndex])
        }
        return trimmed
    }

    private func loadMetadata() -> [String: [String: String]] {
        metadataLock.lock()
        defer { metadataLock.unlock() }
        return (UserDefaults.standard.dictionary(forKey: Self.metadataKey) as? [String: [String: String]]) ?? [:]
    }

    private func saveMetadata(_ metadata: [String: [String: String]]) {
        metadataLock.lock()
        defer { metadataLock.unlock() }
        UserDefaults.standard.set(metadata, forKey: Self.metadataKey)
    }

    private func uiColorFrom(argb: Int32) -> UIColor {
        let raw = UInt32(bitPattern: argb)
        let a = CGFloat((raw >> 24) & 0xFF) / 255.0
        let r = CGFloat((raw >> 16) & 0xFF) / 255.0
        let g = CGFloat((raw >> 8) & 0xFF) / 255.0
        let b = CGFloat(raw & 0xFF) / 255.0
        return UIColor(red: r, green: g, blue: b, alpha: a)
    }

    private func colorArgbFrom(cgColor: CGColor?) -> Int32 {
        guard let cgColor = cgColor else {
            return Int32(bitPattern: 0xFF2E628C)
        }
        let uiColor = UIColor(cgColor: cgColor)
        var r: CGFloat = 0
        var g: CGFloat = 0
        var b: CGFloat = 0
        var a: CGFloat = 1
        if uiColor.getRed(&r, green: &g, blue: &b, alpha: &a) {
            let ai = UInt32((min(max(a, 0), 1) * 255.0).rounded()) & 0xFF
            let ri = UInt32((min(max(r, 0), 1) * 255.0).rounded()) & 0xFF
            let gi = UInt32((min(max(g, 0), 1) * 255.0).rounded()) & 0xFF
            let bi = UInt32((min(max(b, 0), 1) * 255.0).rounded()) & 0xFF
            let value = (ai << 24) | (ri << 16) | (gi << 8) | bi
            return Int32(bitPattern: value)
        }
        return Int32(bitPattern: 0xFF2E628C)
    }
}
