-keep class com.wrs.multiperfil.Profile { *; }
-keep class com.wrs.multiperfil.Fingerprint { *; }
-keep class com.wrs.multiperfil.ProxyConfig { *; }
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
