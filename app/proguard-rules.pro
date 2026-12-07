# ARCore JNI and Session helper rules
-keep class com.google.ar.core.SessionCreateJniHelper { *; }
-keep class com.google.ar.core.Session { *; }
-keep class com.google.ar.core.ArCoreApk { *; }
-keep class com.google.ar.core.Config { *; }
-keep class com.google.ar.core.AugmentedImage { *; }
-keep class com.google.ar.core.AugmentedImageDatabase { *; }
-keep class com.google.ar.core.Pose { *; }
-keep class com.google.ar.core.TrackingState { *; }

-keepclassmembers class com.google.ar.core.SessionCreateJniHelper {
    public static *** *(...);
    private static *** *(...);
}

-keepclassmembers class android.content.pm.ActivityInfo {
    public <fields>;
    public <methods>;
}

# Suppress ProGuard warnings for missing reflection fields in framework.jar (e.g. requiredDisplayCategory)
-dontwarn com.google.ar.core.**
-dontwarn android.content.pm.ActivityInfo
