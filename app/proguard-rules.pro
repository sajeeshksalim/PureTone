# Keep the playback service and its callback (referenced from the manifest / by Android Auto).
-keep class com.sajeesh.puretone.playback.** { *; }
-keep class com.sajeesh.puretone.eq.** { *; }
-keep class com.sajeesh.puretone.carsound.** { *; }
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
