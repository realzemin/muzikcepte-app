# Preserve WebView JavascriptInterface methods
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes *Annotation*,JavascriptInterface

# Keep custom WebView inflated from XML and media playback service
-keep class com.muzikcepte.app.BackgroundAudioWebView { *; }
-keep class com.muzikcepte.app.MusicPlaybackService { *; }

# Suppress optional library warnings while letting R8 optimize & obfuscate
-dontwarn com.onesignal.**
-dontwarn com.google.android.gms.ads.**
-dontwarn com.android.billingclient.**
