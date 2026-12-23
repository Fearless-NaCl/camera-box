-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cinetoolkit.pro.**$$serializer { *; }
-keepclassmembers class com.cinetoolkit.pro.** {
    *** Companion;
}
-keepclasseswithmembers class com.cinetoolkit.pro.** {
    kotlinx.serialization.KSerializer serializer(...);
}
