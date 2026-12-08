plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("kotlin.time.ExperimentalTime") }
    sourceSets.named("main") {
        kotlin.srcDir(rootProject.file("composeApp/src/commonMain/kotlin"))
        kotlin.srcDir(rootProject.file("../../composeApp/src/commonMain/kotlin"))
        kotlin.include("**/NativeReminderPlan.kt")
        kotlin.include("**/model/CustomUi.kt")
        kotlin.include("**/TermStartSettingResult.kt", "**/DateTimeFormatUtil.kt")
        kotlin.include("**/NativeStartupState.kt")
        kotlin.include("**/EditorRecordCache.kt")
        kotlin.include("**/DeveloperSettingsAction.kt")
        kotlin.include("**/PushManager.kt", "**/HarmonyPushManager.kt", "**/PushJobErrors.kt", "**/HarmonyDiagnosticWriter.kt")
        kotlin.include("**/FeedbackFrame.kt", "**/model/ws/*.kt", "**/JsonUtil.kt", "**/ComposeRuntimeCompat.kt", "**/FeedbackInstant.kt")
        kotlin.include("**/SchoolCalendarCacheKey.kt", "**/ManagedImages.kt", "**/SplashPolicy.kt", "**/DiagnosticLogPolicy.kt", "**/NativeProtocol.kt", "**/NativeScoreRows.kt", "**/NativeCalendarEvent.kt", "**/model/response/ScoreResponse.kt")
    }
}

dependencies {
    implementation(libs.atomicfu)
    implementation(libs.coroutines)
    implementation(libs.datetime)
    implementation(libs.kermit)
    implementation(libs.serialization)
    testImplementation(libs.kotlin.test.junit)
}
