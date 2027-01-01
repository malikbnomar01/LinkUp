# Preserve line numbers and SourceFile for crash/stacktrace clarity
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Room database & DAOs
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep @androidx.room.Dao interface com.example.data.local.** { *; }

# Keep Parcelables, Serializable models & data classes accessed via reflection
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# App entry points, Activities, Services, BroadcastReceivers, AppWidgets, Providers
-keep class com.example.LinkUpApplication { *; }
-keep class com.example.MainActivity { *; }
-keep class com.example.shortcuts.** { *; }
-keep class com.example.widget.** { *; }
-keep class com.example.music.MusicPlaybackService { *; }
-keep class com.example.video.VideoPlaybackService { *; }
-keep class com.example.video.LinkUpCastOptionsProvider { *; }
-keep class com.example.tasks.TaskReminderReceiver { *; }
-keep class com.example.tasks.TaskQuickAddActivity { *; }
-keep class com.example.share.service.LinkUpShareTransferService { *; }
-keep class com.example.share.service.RemoteShareTransferService { *; }
-keep class com.example.update.AppUpdateReceiver { *; }
-keep class com.example.data.local.RecentItemsPackageReceiver { *; }

# Kotlin Coroutines & FastStartup
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.flow.**

# Coil image loading
-keep class coil.util.** { *; }
-dontwarn coil.**

# Media3 / ExoPlayer & Cast
-keep class androidx.media3.** { *; }
-keep class com.google.android.gms.cast.** { *; }
-keep class androidx.mediarouter.** { *; }
-dontwarn androidx.media3.**

# OkHttp / Zip4j / PdfBox / ZXing / MLKit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn net.lingala.zip4j.**
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.apache.commons.logging.**
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.zxing.** { *; }

# Keep Firebase / Firestore deserialized models
-keep @androidx.annotation.Keep class * { *; }
-keep class com.example.data.firebase.** { *; }

