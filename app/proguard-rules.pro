# Lelaps release rules. Keep kotlinx.serialization models.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class **$$serializer { *; }

# BouncyCastle: only lightweight Ed25519 classes are used; keep them and silence optional JCA parts.
-keep class org.bouncycastle.crypto.signers.Ed25519Signer { *; }
-keep class org.bouncycastle.crypto.params.Ed25519** { *; }
-dontwarn org.bouncycastle.**
# OkHttp optional platforms
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
# Lelaps data models parsed with kotlinx.serialization
-keep,includedescriptorclasses class eu.lelaps.**$$serializer { *; }
-keepclassmembers class eu.lelaps.** { *** Companion; }
-keepclasseswithmembers class eu.lelaps.** { kotlinx.serialization.KSerializer serializer(...); }
# ML Kit / Firebase components are created by reflection (barcode scanner, GenAI).
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.**.*Registrar { <init>(); }

# Play in-app review (review-ktx 2.0.2) refers to a build-time annotation that is not shipped.
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
