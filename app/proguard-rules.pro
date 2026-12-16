# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.fengkao.timetable.**$$serializer { *; }
-keepclassmembers class com.fengkao.timetable.** { *** Companion; }
-keepclasseswithmembers class com.fengkao.timetable.** { kotlinx.serialization.KSerializer serializer(...); }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# ── 取件码聚合（快递与身份码） ──────────────────────────────
# EncryptedSharedPreferences 依赖 Tink，Tink 的注解只在编译期存在
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
# Tink 通过反射挑选实现，混淆后容易在部分机型上初始化失败
-keep class com.google.crypto.tink.** { *; }
# KeysDownloader 只在「远程下载密钥集」时才会用到，App 里不走这条路
-dontwarn com.google.api.client.http.**
-dontwarn org.joda.time.**
-keep class com.fengkao.timetable.data.pickup.** { *; }

# WebView JS 桥接方法（校园地图导航等）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
