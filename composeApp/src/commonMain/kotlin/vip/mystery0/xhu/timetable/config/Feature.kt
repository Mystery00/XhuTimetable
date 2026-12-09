package vip.mystery0.xhu.timetable.config

import vip.mystery0.xhu.timetable.feature.FeatureHub

const val DEFAULT_HARMONY_MIGRATION_STORE_URI =
    "store://appgallery.huawei.com/app/detail?id=vip.mystery0.xhu.timetable.hw"

enum class Feature(val key: String, private val defaultValue: Boolean) {
    JRSC("switch_jinrishici", false),
    HARMONY_MIGRATION_PROMPT("switch_harmony_migration_prompt", false),
    ;

    fun isEnabled(): Boolean = FeatureHub.isEnabled(key, defaultValue)
}

enum class FeatureString(val key: String, private val defaultValue: String) {
    JPUSH_APP_KEY("jpush_api_key", "disable"),
    LOGIN_LABEL("data_login_label", ""),
    HARMONY_MIGRATION_STORE_URI("data_harmony_migration_store_uri", DEFAULT_HARMONY_MIGRATION_STORE_URI),
    ;

    fun getValue(): String = FeatureHub.getValue(key, defaultValue)
}

fun trackEvent(event: String) {
}