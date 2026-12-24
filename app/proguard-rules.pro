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

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**

# --- Plexo release shrinking (R8) ---
# Plugin engines and extractors rely on reflection/dynamic loading; keep them intact.
# NewPipe Extractor: only the parts it loads by name (NewPipe's own rules), so the rest shrinks.
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.schabi.newpipe.extractor.services.youtube.protos.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
-keep class org.jsoup.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class app.cash.quickjs.** { *; }
-keep class com.example.plugins.** { *; }
-keep class com.example.data.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn org.mozilla.javascript.**
-dontwarn org.schabi.newpipe.extractor.**
-dontwarn com.google.protobuf.**
-dontwarn org.jsoup.**
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit

# Telegram (TDLib) is called from native code by class and field name.
-keep class org.drinkless.tdlib.** { *; }

# Anime4K uses Media3 video effects, which the player loads by name.
-keep class androidx.media3.effect.** { *; }

# Study mode / Clean board (TensorFlow Lite runner)
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Smaller code: private access widened where safe. (Packages are kept so the baseline profile still matches.)
-allowaccessmodification

# 8K formats: the app reads these YouTube answer fields by name (see HighResFormats).
-keepclassmembers class org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor {
  private ** *StreamingData;
  private ** playerResponse;
  private java.lang.String *Cpn;
  private java.lang.String *PoToken;
}

# Smart pause: ML Kit face detection finds its parts by name at run time; keep them whole.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_face** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common** { *; }
-keep class com.google.android.gms.internal.mlkit_common** { *; }
-keep class com.google.android.gms.vision.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.firebase.components.** { *; }
-dontwarn com.google.mlkit.**


# YouTube reader (NewPipe Extractor 0.27+): keep it whole, it looks parts up by name.
-keep class org.schabi.newpipe.extractor.** { *; }
