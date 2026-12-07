package vip.mystery0.xhu.timetable.nativeui

internal object ManagedImages {
    private val imported = Regex("image-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|jpeg|png|webp|heic|heif|gif|bmp|img)")
    private val legacy = Regex("([0-9a-f]{64})-[0-9]{1,19}\\.(jpg|jpeg|png|webp)")

    fun isImport(root: String, path: String) =
        path.substringBeforeLast('/') == root && imported.matches(path.substringAfterLast('/'))

    fun legacyHash(name: String): String? = legacy.matchEntire(name)?.groupValues?.get(1)

    fun canReclaim(root: String, path: String, avatar: String?, background: String?): Boolean =
        path != avatar && path != background && (isImport(root, path) ||
            (path.substringBeforeLast('/') == "$root/Pictures/background" && legacyHash(path.substringAfterLast('/')) != null))
}

internal class RemoteImageName(private val hash: String, val legacyHash: String, extension: String) {
    init {
        require(hash.matches(Regex("[0-9a-f]{64}")) && legacyHash.matches(Regex("[0-9a-f]{64}")))
        require(extension.matches(Regex("[a-z0-9]{1,8}")))
    }

    val fileName = "$hash.$extension"

    fun matches(root: String, path: String?): Boolean {
        if (path == null || path.substringBeforeLast('/') != "$root/Pictures/background") return false
        val name = path.substringAfterLast('/')
        return (name.substringBeforeLast('.') == hash && name.substringAfterLast('.').matches(Regex("[a-z0-9]{1,8}"))) ||
            ManagedImages.legacyHash(name) == legacyHash
    }
}
