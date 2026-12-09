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

# Keep Kotlin metadata and reflection attributes for Moshi / Retrofit / Coroutines
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Keep Retrofit & Moshi updater models and generated adapters
-keep class com.example.core.updater.** { *; }
-keep interface com.example.core.updater.** { *; }

# Keep OpenCV JNI classes called by native libopencv_java4.so
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# Keep ML Kit, reCAPTCHA Enterprise & Firebase consumer safety
-keep class com.google.android.recaptcha.** { *; }
-dontwarn com.google.android.recaptcha.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.firebase.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

