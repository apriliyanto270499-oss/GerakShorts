# ProGuard rules for GerakShorts Studio
-keepattributes *Annotation*
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class com.gerakshorts.studio.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
