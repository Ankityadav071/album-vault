# Keep kotlinx.serialization generated serializers and Companion accessors
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.personal.albumvault.**$$serializer { *; }
-keepclassmembers class com.personal.albumvault.** {
    *** Companion;
}
-keepclasseswithmembers class com.personal.albumvault.** {
    kotlinx.serialization.KSerializer serializer(...);
}
