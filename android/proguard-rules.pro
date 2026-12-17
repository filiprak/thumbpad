## kotlinx.serialization (stored PCs and settings)
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.thumbpad.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

## BouncyCastle: only the lightweight API is used (X25519, ChaCha20-Poly1305, HMAC-SHA256)
-dontwarn org.bouncycastle.**
