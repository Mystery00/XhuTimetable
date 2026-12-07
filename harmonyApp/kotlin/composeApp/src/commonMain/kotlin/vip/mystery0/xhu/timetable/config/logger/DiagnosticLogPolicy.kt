package vip.mystery0.xhu.timetable.config.logger

internal object DiagnosticLogPolicy {
    private const val DAY = 86_400_000L
    private const val UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
    private val archive = Regex("(?:log-$UUID\\.zip|$UUID)")
    private val rotated = Regex("(runtime|crash)-$UUID\\.log")

    fun isLog(name: String) = name == "runtime.log" || rotated.matches(name)

    fun toRemove(files: Map<String, Long>, now: Long): List<String> {
        val owned = files.filterKeys(::isLog)
        val (expired, recent) = owned.entries.partition { now - it.value >= 7 * DAY }
        val excess = recent.filter { it.key != "runtime.log" }
            .groupBy { it.key.substringBefore('-') }
            .values.flatMap { group -> group.sortedByDescending { it.value }.drop(5) }
        return (expired + excess).map { it.key }
    }

    fun isExpiredExport(name: String, modified: Long, now: Long) =
        archive.matches(name) && now - modified >= DAY
}
