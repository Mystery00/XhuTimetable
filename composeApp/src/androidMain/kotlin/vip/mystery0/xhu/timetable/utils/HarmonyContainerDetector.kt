package vip.mystery0.xhu.timetable.utils

import android.content.Context
import android.os.Build
import java.io.File

internal data class HarmonyEnvironment(
    val manufacturer: String? = null,
    val brand: String? = null,
    val model: String? = null,
    val device: String? = null,
    val board: String? = null,
    val hardware: String? = null,
    val display: String? = null,
    val fingerprint: String? = null,
    val release: String? = null,
    val sdk: Int? = null,
    val installSources: Map<String, String?> = emptyMap(),
    val properties: Map<String, String?> = emptyMap(),
    val cgroup: String? = null,
)

class HarmonyContainerResult internal constructor(
    private val environment: HarmonyEnvironment,
    val matchedReasons: List<String>,
) {
    val isLikelyHarmonyContainer: Boolean get() = matchedReasons.isNotEmpty()

    private val verdict get() = if (isLikelyHarmonyContainer) "疑似卓易通环境" else "未命中卓易通特征"
    private val reasons get() = "原因：${matchedReasons.joinToString("；").ifEmpty { "无" }}"

    fun summary(): String = with(environment) {
        buildString {
            appendLine(verdict)
            appendLine(reasons)
            appendLine("厂商 / 品牌 / 型号：${manufacturer.shown()} / ${brand.shown()} / ${model.shown()}")
            appendLine("Android ${release.shown()}（API ${sdk ?: "未知"}）")
            val sources = installSources.filterValues { !it.isNullOrBlank() }
            appendLine("安装来源：${sources.entries.joinToString("；") { "${it.key}=${it.value}" }.shown()}")
            append("cgroup：${cgroupLines(cgroup).firstOrNull().shown()}")
        }
    }

    fun report(): String = with(environment) {
        buildString {
            appendLine(verdict)
            appendLine(reasons)
            appendLine()
            appendLine("[Build]")
            appendLine("MANUFACTURER=${manufacturer.shown()}")
            appendLine("BRAND=${brand.shown()}")
            appendLine("MODEL=${model.shown()}")
            appendLine("DEVICE=${device.shown()}")
            appendLine("BOARD=${board.shown()}")
            appendLine("HARDWARE=${hardware.shown()}")
            appendLine("DISPLAY=${display.shown()}")
            appendLine("FINGERPRINT=${fingerprint.shown()}")
            appendLine("VERSION.RELEASE=${release.shown()}")
            appendLine("VERSION.SDK_INT=${sdk ?: "未知"}")
            appendLine()
            appendLine("[安装来源]")
            installSources.forEach { (role, value) -> appendLine("$role=${value.shown()}") }
            appendLine()
            appendLine("[系统属性]")
            properties.forEach { (key, value) -> appendLine("$key=${value.shown()}") }
            appendLine()
            appendLine("[/proc/self/cgroup]")
            append(cgroupLines(cgroup).joinToString("\n").shown())
        }
    }
}

private fun String?.shown(): String = this?.takeIf { it.isNotBlank() } ?: "未获取"

// android 本身就含有 droi；只允许独立的包名段或设备标记命中。
private val droiMarker = Regex("(?<![a-z0-9])(?:droi|droitong)(?![a-z0-9])", RegexOption.IGNORE_CASE)
private val cgroupRuntimeMarker = Regex("isulad|anco", RegexOption.IGNORE_CASE)
private const val CHARACTERISTICS = "ro.build.characteristics"

private fun cgroupLines(cgroup: String?): List<String> {
    val lines = cgroup.orEmpty().lineSequence().filter { it.isNotBlank() }.toList()
    val signals = lines.filter { line ->
        cgroupRuntimeMarker.containsMatchIn(line) || droiMarker.containsMatchIn(line) ||
            line.contains("lxc", ignoreCase = true) || line.contains("container", ignoreCase = true)
    }
    return signals.ifEmpty { lines.take(3) }
}

object HarmonyContainerDetector {
    private val installerMarkers = setOf("droi", "droitong", "zhuoyi", "zyt", "easyabroad")
    private val propertyKeys = listOf(
        CHARACTERISTICS, "hw_sc.build.platform.version", "ro.build.hw_emui_api_level",
        "ro.product.brand", "ro.product.model", "ro.build.version.ohos", "const.product.software.version",
    )

    /** 同步读取当前应用可见的信息；调用方应在 IO 线程执行，不需要额外权限。 */
    fun detect(context: Context): HarmonyContainerResult {
        val sdk = readValue { Build.VERSION.SDK_INT }
        val getProperty = readValue {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
        }
        return evaluate(HarmonyEnvironment(
            manufacturer = readValue { Build.MANUFACTURER },
            brand = readValue { Build.BRAND },
            model = readValue { Build.MODEL },
            device = readValue { Build.DEVICE },
            board = readValue { Build.BOARD },
            hardware = readValue { Build.HARDWARE },
            display = readValue { Build.DISPLAY },
            fingerprint = readValue { Build.FINGERPRINT },
            release = readValue { Build.VERSION.RELEASE },
            sdk = sdk,
            installSources = readValue { installSources(context) }.orEmpty(),
            properties = propertyKeys.associateWith { key -> readValue { getProperty?.invoke(null, key) as? String } },
            cgroup = readValue { File("/proc/self/cgroup").readText() },
        ))
    }

    @Suppress("DEPRECATION")
    private fun installSources(context: Context): Map<String, String?> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val info = readValue { context.packageManager.getInstallSourceInfo(context.packageName) }
        mapOf(
            "installingPackageName" to readValue { info?.installingPackageName },
            "initiatingPackageName" to readValue { info?.initiatingPackageName },
            "originatingPackageName" to readValue { info?.originatingPackageName },
        )
    } else {
        mapOf("installerPackageName" to readValue { context.packageManager.getInstallerPackageName(context.packageName) })
    }

    internal fun evaluate(environment: HarmonyEnvironment): HarmonyContainerResult = with(environment) {
        val reasons = buildList {
            if ((manufacturer.equals("HUAWEI", true) || brand.equals("HUAWEI", true)) && sdk != null && sdk >= 34) {
                add("华为设备且 API $sdk ≥ 34")
            }
            for ((role, source) in installSources) {
                if (source != null && source.split('.').any { it.lowercase() in installerMarkers }) {
                    add("$role=$source")
                }
            }
            cgroupRuntimeMarker.find(cgroup.orEmpty())?.let { add("cgroup 包含 ${it.value}") }
            for ((source, value) in listOf(CHARACTERISTICS to properties[CHARACTERISTICS], "Build.DISPLAY" to display)) {
                if (value == null) continue
                val marker = droiMarker.find(value)?.value ?: "anco".takeIf { value.contains(it, ignoreCase = true) }
                if (marker != null) add("$source 包含 $marker")
            }
        }
        HarmonyContainerResult(environment, reasons)
    }

    // 不同 ROM 的隐藏 API 和安装来源可能不可访问，单项失败不能丢弃其他诊断信息。
    private inline fun <T> readValue(read: () -> T): T? = try {
        read()
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }
}
