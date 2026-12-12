# KB Gardens Release R8 / ProGuard Rules

# Preserve Cloud Firestore Java POJO models (reflection serialization & deserialization)
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep class com.kbgardens.data.model.** { *; }
-keepclassmembers class com.kbgardens.data.model.** { *; }

# Keep Kotlin Metadata for reflection, Coroutines, and Firebase AI Logic
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keep class kotlin.Metadata { *; }

# Firebase AI Logic & Play Integrity / App Check
-keep class com.google.firebase.ai.** { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn kotlinx.serialization.**

# Firebase Messaging service entry point
-keep class com.kbgardens.notifications.KbFirebaseMessagingService { *; }

# Strip all android.util.Log debug/verbose/info/warn calls in release bytecode
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int d(...);
    public static int w(...);
}

# ML Kit on-device text recognition & Google Play Services tasks
-keepclassmembers class * {
    @com.google.android.gms.common.annotation.KeepName *;
}
-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**

# Coil 3 / OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
