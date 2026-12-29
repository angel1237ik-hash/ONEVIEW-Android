# ONEVIEW release ProGuard / R8 rules
-keepattributes *Annotation*
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}
-keepclassmembers class * {
    @androidx.room.Entity <fields>;
}
-dontwarn kotlinx.serialization.**
