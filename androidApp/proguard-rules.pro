# 保留崩溃堆栈文件名、行号与注解/泛型签名，便于排查线上问题并支持反射/序列化注解
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# 保留 JNI 差分补丁原生调用入口
-keep class vip.mystery0.xhu.timetable.utils.BsPatch { *; }

# 保留 Navigation Compose 类型安全路由及桌面快捷方式启动路由枚举
-keep class vip.mystery0.xhu.timetable.ui.navigation.** { *; }
-keep enum vip.mystery0.xhu.timetable.ui.activity.NavActivity$InitRoute { *; }

# 保留推送接收器子类
-keep class * extends cn.jpush.android.service.JPushMessageReceiver { *; }

# Compose 运行时追踪辅助方法无副作用，Release 阶段允许 R8 裁剪
-assumenosideeffects public class androidx.compose.runtime.ComposerKt {
    boolean isTraceInProgress();
    void traceEventStart(int,int,int,java.lang.String);
    void traceEventStart(int,java.lang.String);
    void traceEventEnd();
}

# OkHttp / Ktor 可选 JVM TLS 后端，Android 平台不存在，忽略缺失引用警告
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
