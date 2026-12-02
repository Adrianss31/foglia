# Keep kotlinx.serialization models & serializers for R8
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.adrianss31.foglia.data.**$$serializer { *; }
-keepclassmembers class io.github.adrianss31.foglia.data.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.adrianss31.foglia.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
