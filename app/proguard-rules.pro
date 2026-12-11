# Keep Android entry points and AIDL interfaces while allowing aggressive R8 shrinking
-keep class com.automatetasks.app.plugin.IReactivePluginService* { *; }
-keep class * extends android.app.Service
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.accessibilityservice.AccessibilityService
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn rikka.shizuku.**
