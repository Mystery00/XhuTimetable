package vip.mystery0.xhu.timetable.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HarmonyContainerDetectorTest {
    @Test
    fun rawDetailsMatchTheCompleteReportWithoutRepeatingTheVerdict() {
        val result = HarmonyContainerDetector.evaluate(HarmonyEnvironment(cgroup = "0::/anco/demo"))
        val details = result.rawDetails()
        assertEquals(
            listOf("[Build]", "[安装来源]", "[系统属性]", "[/proc/self/cgroup]"),
            details.lineSequence().filter { it.startsWith("[") }.toList(),
        )
        assertTrue(details.endsWith("0::/anco/demo"))
        assertEquals("疑似卓易通环境\n原因：cgroup 包含 anco\n\n$details", result.report())
    }

    @Test
    fun huaweiHeuristicRequiresMatchingVendorAndAtLeastApi34() {
        val cloud = HarmonyEnvironment(manufacturer = "HUAWEI", model = "SUP-AL91", sdk = 36)
        for (environment in listOf(cloud, HarmonyEnvironment(brand = "huawei", sdk = 34))) {
            assertTrue(HarmonyContainerDetector.evaluate(environment).isLikelyHarmonyContainer)
        }
        for (environment in listOf(cloud.copy(sdk = 31), cloud.copy(sdk = 33), cloud.copy(manufacturer = "Other"))) {
            assertFalse(HarmonyContainerDetector.evaluate(environment).isLikelyHarmonyContainer)
        }
    }

    @Test
    fun recognizesInstallerAndRuntimeSignalsIndependently() {
        for (role in listOf("installingPackageName", "initiatingPackageName", "originatingPackageName", "installerPackageName")) {
            for (marker in listOf("droi", "droitong", "zhuoyi", "zyt", "easyabroad")) {
                val result = HarmonyContainerDetector.evaluate(HarmonyEnvironment(installSources = mapOf(role to "com.$marker")))
                assertTrue(result.isLikelyHarmonyContainer, "$role: $marker")
                assertTrue(result.report().contains(role))
            }
        }
        for (environment in listOf(
            HarmonyEnvironment(cgroup = "1:cpu:/isulad/123"), HarmonyEnvironment(cgroup = "0::/anco/service"),
            HarmonyEnvironment(display = "Anco-123"), HarmonyEnvironment(properties = mapOf("ro.build.characteristics" to "phone,anco")),
        )) {
            assertTrue(HarmonyContainerDetector.evaluate(environment).isLikelyHarmonyContainer)
        }
    }

    @Test
    fun cgroupDisplaysOnlySignalLinesOrFirstThreeLinesWhenNoneMatch() {
        val ordinary = "0::/android\n1:cpu:/normal\n2:sched:/root\n3:freezer:/fourth"
        val fallback = HarmonyContainerDetector.evaluate(HarmonyEnvironment(cgroup = ordinary)).report()
        assertTrue(ordinary.lines().take(3).all { it in fallback })
        assertFalse("fourth" in fallback)
        for (marker in listOf("lxc", "container", "droi", "droitong")) {
            val line = "4:cpu:/service/$marker"
            val result = HarmonyContainerDetector.evaluate(HarmonyEnvironment(cgroup = "$ordinary\n$line"))
            assertFalse(result.isLikelyHarmonyContainer)
            assertTrue(line in result.report())
            assertFalse("0::/android" in result.report())
        }
    }

    @Test
    fun summaryIncludesVerdictAndAllReasonsWhileReportRetainsDiagnosticValues() {
        val environment = HarmonyEnvironment(manufacturer = "HUAWEI", sdk = 36, model = "SUP-AL91",
            installSources = mapOf("originatingPackageName" to "com.droi"), cgroup = "0::/isulad/demo")
        val result = HarmonyContainerDetector.evaluate(environment)
        assertTrue(result.matchedReasons.size >= 3)
        assertTrue(result.matchedReasons.all { it in result.summary() })
        assertTrue(result.summary().lines().size > 1)
        assertTrue("疑似" in result.summary())
        assertTrue(listOf("SUP-AL91", "com.droi", "0::/isulad/demo").all { it in result.report() })
        val ordinary = HarmonyContainerDetector.evaluate(HarmonyEnvironment(
            manufacturer = "Acme", brand = "Example", model = "Phone123", release = "15", sdk = 35,
            installSources = mapOf("installingPackageName" to "com.android.vending"), cgroup = "0::/normal",
        )).summary()
        assertTrue(listOf("Acme", "Example", "Phone123", "15", "35", "com.android.vending", "0::/normal", "未命中", "原因").all { it in ordinary })
        val empty = HarmonyContainerDetector.evaluate(HarmonyEnvironment())
        assertFalse(empty.isLikelyHarmonyContainer)
        assertTrue("未" in empty.summary())
    }

    @Test
    fun ordinaryAndroidIdentifiersDoNotMatchDroi() {
        for (installer in listOf("com.android.vending", "com.android.packageinstaller")) {
            val result = HarmonyContainerDetector.evaluate(HarmonyEnvironment(
                installSources = mapOf("installingPackageName" to installer),
                properties = mapOf("ro.build.characteristics" to "android,default"),
                display = "Android 15 release-keys",
                cgroup = "0::/android/apps/com.android.vending",
            ))
            assertFalse(result.isLikelyHarmonyContainer, result.report())
            assertTrue(result.matchedReasons.isEmpty())
        }
    }

    @Test
    fun installerMarkersCannotBePartOfLongerPackageSegments() {
        for (source in listOf("com.lazytools.store", "com.zhuoyishops.store", "com.myeasyabroad.store")) {
            val result = HarmonyContainerDetector.evaluate(HarmonyEnvironment(installSources = mapOf("initiatingPackageName" to source)))
            assertFalse(result.isLikelyHarmonyContainer, source)
        }
    }

    @Test
    fun completeDroiMarkersAreRecognizedAcrossSourcesButEmbeddedTextIsNot() {
        for (marker in listOf("droi", "DroiTong", "android", "droidism", "xdroitong")) {
            val expected = marker in listOf("droi", "DroiTong")
            val environments = listOf(
                HarmonyEnvironment(installSources = mapOf("installingPackageName" to "com.$marker.store")),
                HarmonyEnvironment(properties = mapOf("ro.build.characteristics" to "phone,$marker")),
                HarmonyEnvironment(display = "Android-$marker.1"),
            )
            for (environment in environments) {
                val result = HarmonyContainerDetector.evaluate(environment)
                assertTrue(result.isLikelyHarmonyContainer == expected, result.report())
            }
        }
    }
}
