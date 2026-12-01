-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.nava.music.data.backup.**$$serializer { *; }
-keepclassmembers class com.nava.music.data.backup.** {
    *** Companion;
}
-keepclasseswithmembers class com.nava.music.data.backup.** {
    kotlinx.serialization.KSerializer serializer(...);
}
