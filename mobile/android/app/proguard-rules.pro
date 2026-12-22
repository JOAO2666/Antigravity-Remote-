# R8 rules for the release build. Libraries that ship consumer rules (CameraX, Compose,
# coroutines) bring their own; the entries below are the ones R8 can't infer.

# --- JNI (P2P/agy-p2p-jni) ---
# libagy_p2p_jni.so exports Java_moe_n4tsu_agyremote_net_NativeP2P_*, so the class name and the native
# method names must survive. Rust calls Listener.onEvent(String) by name through env.call_method.
-keepclasseswithmembernames,includedescriptorclasses class moe.n4tsu.agyremote.net.NativeP2P {
    native <methods>;
}
-keep class moe.n4tsu.agyremote.net.NativeP2P { *; }
-keep interface moe.n4tsu.agyremote.net.NativeP2P$Listener { *; }
-keep class * implements moe.n4tsu.agyremote.net.NativeP2P$Listener {
    public void onEvent(java.lang.String);
}

# --- CameraX ---
# Camera2Config.DefaultProvider is looked up by name from the manifest metadata.
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider { *; }

# --- Backdrop / Liquid Glass (io.github.kyant0:backdrop, :shapes) ---
# No reflection, but keep it intact so AGSL shader effects can't be stripped or merged.
-keep class com.kyant.backdrop.** { *; }
-keep class com.kyant.shapes.** { *; }
-dontwarn com.kyant.**

# Keep line numbers for readable Play Console crash reports (upload mapping.txt with each release).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# zxing-cpp: native code calls back into these classes by name.
-keep class zxingcpp.** { *; }

# ==============================================================================
# Local Android WorkSpace Runtime Keep Rules
# ==============================================================================

-keepclasseswithmembernames class * {
    native <methods>;
}

-keep class com.androidworkspace.runtime.** {
    native <methods>;
    <fields>;
    <methods>;
}
-keep class com.androidworkspace.runtime.PtyNative { *; }
-keep class com.androidworkspace.runtime.CommandResult { *; }
-keep class com.androidworkspace.runtime.DiagnosticsInfo { *; }
-keep class com.androidworkspace.runtime.DiagnosticsCollector { *; }
-keep class com.androidworkspace.runtime.AlpineInstallState { *; }

-dontwarn androidx.compose.**

-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

-keep class com.androidworkspace.chat.** { *; }
-keep class com.androidworkspace.service.** { *; }
-keep class com.androidworkspace.model.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Termux Terminal Emulator & Canvas View
-keep class com.termux.terminal.** { *; }
-keep class com.termux.view.** { *; }
-dontwarn com.termux.**

# OkHttp & Android Networking / Browser Custom Tabs
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class androidx.browser.customtabs.** { *; }

# Room & WorkManager (used by Jetpack Glance; R8 Full Mode strips <init>() without explicit member rules)
-keep class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keep class androidx.work.impl.WorkDatabase { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.InputMerger {
    public <init>();
}
-keep class androidx.work.WorkerParameters { *; }
-keep class * implements androidx.startup.Initializer {
    public <init>();
}

# General Keep Rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-dontwarn android.webkit.**
-keep public class * extends android.app.Service { public <init>(); }
-keep public class * extends android.app.Activity { public <init>(); }
-keep public class * extends android.app.Application { public <init>(); }
-keep public class * extends android.content.BroadcastReceiver { public <init>(...); }
-keep public class * extends android.content.ContentProvider { public <init>(); }

# Dynamic Model Repository & Quota Data Classes
-keep class com.androidworkspace.runtime.DynamicModelRepository { *; }
-keep class com.androidworkspace.runtime.QuotaWindow { *; }
-keep class com.androidworkspace.runtime.QuotaGroup { *; }
-keep class com.androidworkspace.runtime.QuotaInfo { *; }

# Jetpack Glance Home Screen Widgets
-keep class com.androidworkspace.widget.** { *; }
-keep public class * extends androidx.glance.appwidget.GlanceAppWidget {
    public <init>();
}
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keepclassmembers class * extends androidx.glance.appwidget.protobuf.GeneratedMessageLite {
    <fields>;
}

# WebView JavaScript Bridges (KaTeX math sizing)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
