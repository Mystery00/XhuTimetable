package vip.mystery0.xhu.timetable.nativeui

internal data class SchoolCalendarCacheKey private constructor(val directory: String, val filename: String, val legacyFilename: String?) {
    companion object {
        private val digestPattern = Regex("[a-f0-9]{64}")
        private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

        fun accepts(url: String): Boolean {
            if (url.length !in 1..8192 || url.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
            if (!url.startsWith("https://") && !url.startsWith("http://")) return false
            val location = url.substringAfter("://").substringBefore('?').substringBefore('#')
            val authority = location.substringBefore('/')
            if (authority.isEmpty() || '@' in authority || '%' in authority || authority.startsWith(':')) return false
            val path = location.substringAfter('/', "").replace("%2f", "/", ignoreCase = true)
                .replace("%2e", ".", ignoreCase = true)
            return !path.contains("%00", ignoreCase = true) && !path.contains("%5c", ignoreCase = true) &&
                path.split('/').none { it == "." || it == ".." }
        }

        fun from(url: String, digest: (String) -> String): SchoolCalendarCacheKey {
            require(accepts(url)) { "校历图片地址无效" }
            val hash = digest(url)
            require(digestPattern.matches(hash)) { "校历缓存标识无效" }
            fun filename(path: String): String {
                val ext = path.substringAfterLast('.', "").lowercase().takeIf { it in imageExtensions } ?: "jpg"
                return "校历.$ext"
            }
            val path = url.substringAfter("://").substringBefore('?').substringBefore('#').substringAfter('/', "")
            val name = filename(path.substringAfterLast('/'))
            val oldName = filename(url.substringBefore('?'))
            return SchoolCalendarCacheKey(hash, name, oldName.takeIf { it != name })
        }
    }
}
