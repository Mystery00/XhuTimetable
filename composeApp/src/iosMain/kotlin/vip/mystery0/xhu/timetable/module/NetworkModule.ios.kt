package vip.mystery0.xhu.timetable.module

import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinClientEngineConfig

actual fun httpClientEngine(): HttpClientEngineFactory<HttpClientEngineConfig> = Darwin

actual fun httpClientEngineConfig(config: HttpClientEngineConfig, timeout: Long) {
    if (timeout > 0) {
        val darwinConfig = config as? DarwinClientEngineConfig ?: return
        darwinConfig.configureRequest {
            setTimeoutInterval(timeout.toDouble())
        }
    }
}

actual fun userAgent(): String = ""
