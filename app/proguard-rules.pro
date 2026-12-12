# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Keep line numbers for diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep all JNI native methods and NativeRendererBridge exact signatures
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.heaven.design.studio.android.engine3d.NativeRendererBridge { *; }

# Keep Room database, entities, and DAOs
-keep class com.heaven.design.studio.android.data.local.HeavenStudioDatabase { *; }
-keep class com.heaven.design.studio.android.data.local.HeavenStudioDatabase_Impl { *; }
-keep class com.heaven.design.studio.android.data.local.ProjectEntity { *; }
-keep class com.heaven.design.studio.android.data.local.ProjectDao { *; }
-keep class * extends androidx.room.RoomDatabase
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# Keep domain enums used with JSON name()/valueOf serialization
-keep enum com.heaven.design.studio.android.domain.model.** { *; }
-keep enum com.heaven.design.studio.android.io.** { *; }

-dontwarn javax.annotation.**
-dontwarn org.slf4j.**
