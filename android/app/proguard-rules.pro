# ONEVIEW release ProGuard / R8 rules
-keepattributes *Annotation*
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}
-keepclassmembers class * {
    @androidx.room.Entity <fields>;
}
-dontwarn kotlinx.serialization.**

# commons-compress refers to optional codecs that are not bundled (Brotli, Pack200).
-dontwarn com.github.luben.zstd.**
# Called from native code.
-keep class com.github.luben.zstd.** { *; }
-keep class org.videolan.libvlc.** { *; }
-keep class com.awxkee.jxlcoder.** { *; }
# The Access reader finds its logging classes by name; without them no database opens in the release build.
-keep class org.apache.commons.logging.LogFactory { *; }
-keep class org.apache.commons.logging.impl.LogFactoryImpl { *; }
-keep class org.apache.commons.logging.impl.NoOpLog { *; }
-keep class org.apache.commons.logging.impl.WeakHashtable { *; }
-keep class com.healthmarketscience.jackcess.** { *; }
# Optional parts of the Access and Outlook readers that are not bundled.
-dontwarn org.apache.commons.logging.**
-dontwarn org.apache.log**
# Objects embedded in Access files; ONEVIEW only shows their size.
-dontwarn org.apache.poi.**
-dontwarn javax.servlet.**
# Jackcess evaluates default values and rules with it; DatabaseFiles switches that off.
-dontwarn javax.script.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
