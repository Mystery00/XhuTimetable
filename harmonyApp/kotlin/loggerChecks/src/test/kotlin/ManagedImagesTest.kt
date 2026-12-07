import vip.mystery0.xhu.timetable.nativeui.ManagedImages
import vip.mystery0.xhu.timetable.nativeui.RemoteImageName
import kotlin.test.*

class ManagedImagesTest {
    private val root = "/private/files"
    private val name = "image-8d9646fc-cd3a-4bc8-9bff-a362942e7ec0"
    private val old = "$root/$name.jpg"
    private val hash = "a".repeat(64)
    private val legacyHash = "b".repeat(64)
    private val remote = RemoteImageName(hash, legacyHash, "webp")
    private val dir = "$root/Pictures/background"

    @Test fun importedImagesRequireExactParentAndFilename() {
        for (ext in listOf("jpg", "heic", "img")) assertTrue(ManagedImages.isImport(root, "$root/$name.$ext"))
        for (path in listOf("$root/../files/$name.jpg", "$root/sub/$name.jpg", "/outside/$name.jpg",
            "$old.tmp", "$old\u0000", "$root/image-not-a-uuid.jpg", "$root/$name.zip", "$root/$name.jpg/child")) {
            assertFalse(ManagedImages.isImport(root, path), path)
        }
    }

    @Test fun replacementAndResetProtectBothLiveReferences() {
        assertTrue(ManagedImages.canReclaim(root, old, "$root/new.jpg", null))
        assertTrue(ManagedImages.canReclaim(root, old, null, null))
        assertFalse(ManagedImages.canReclaim(root, old, old, null))
        assertFalse(ManagedImages.canReclaim(root, old, null, old))
        assertFalse(ManagedImages.canReclaim(root, "$root/other.jpg", null, null))
        assertFalse(ManagedImages.canReclaim(root, "$dir/$hash.webp", null, null))
        assertTrue(ManagedImages.canReclaim(root, "$dir/$legacyHash-1700000000000.jpg", null, null))
    }

    @Test fun stableAndLegacySelectionsOnlyMatchTheGalleryDirectory() {
        assertEquals("$hash.webp", remote.fileName)
        assertEquals(remote.fileName, RemoteImageName(hash, "c".repeat(64), "webp").fileName)
        assertTrue(remote.matches(root, "$dir/$hash.webp"))
        assertTrue(remote.matches(root, "$dir/$legacyHash-1700000000000.jpg"))
        assertFalse(remote.matches(root, "$root/$hash.webp"))
        assertFalse(remote.matches(root, "$dir/$legacyHash-not-time.jpg"))
        assertFalse(remote.matches(root, "$dir/../background/$hash.webp"))
        assertFails { RemoteImageName(hash, legacyHash, "../jpg") }
    }
}
