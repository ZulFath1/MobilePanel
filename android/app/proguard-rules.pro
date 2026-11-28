-keep class com.rustpanel.app.security.UsbTokenProvider { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.rustpanel.app.data.**$$serializer { *; }
-keepclassmembers class com.rustpanel.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.rustpanel.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
