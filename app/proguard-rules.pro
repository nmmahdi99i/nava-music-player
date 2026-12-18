-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, Exceptions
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

# Keep playback service, MediaButtonReceiver, and Media3 session/resumption callbacks
-keep class com.nava.music.playback.NavaPlaybackService { *; }
-keep class androidx.media3.session.MediaButtonReceiver { *; }
-keep class androidx.media3.session.MediaLibraryService { *; }
-keep class androidx.media3.session.MediaSessionService { *; }
-keep class androidx.media3.session.MediaSession { *; }
-keep class androidx.media3.session.MediaLibrarySession { *; }
-keep class * implements androidx.media3.session.MediaSession$Callback { *; }
-keep class * implements androidx.media3.session.MediaLibrarySession$Callback { *; }
-keep class androidx.media3.session.DefaultMediaNotificationProvider { *; }
-keep class * implements androidx.media3.session.MediaNotification$Provider { *; }

# Keep Media3 player/metadata models and Guava ListenableFuture used by session callbacks
-keep class androidx.media3.common.Player { *; }
-keep class androidx.media3.common.MediaItem** { *; }
-keep class androidx.media3.common.MediaMetadata** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep interface com.google.common.util.concurrent.ListenableFuture { *; }
