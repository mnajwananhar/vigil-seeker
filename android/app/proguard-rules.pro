# Keep Room / WorkManager generated implementations and workers under AGP 9 R8 full mode
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.** { *; }
-keep class com.vigilseeker.app.worker.** { *; }
-keep class com.vigilseeker.app.nfc.** { *; }
-keep class com.vigilseeker.app.assist.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Keep CameraX & ML Kit Barcode Scanning reflective factories
-keep class androidx.camera.** { *; }
-keep class com.google.mlkit.** { *; }

# Keep Seeker Connect / MWA serialization & callbacks + OkHttp WebSocket
-keep class com.solanamobile.** { *; }
-keep class com.solana.mobilewalletadapter.** { *; }
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
