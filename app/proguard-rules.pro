# Release build: code is shrunk and obfuscated (R8). Keep only what reflection needs.

# kotlinx.serialization: generated serializers of the app's own classes.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class app.serein.wallet.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class app.serein.wallet.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Mobile Wallet Adapter speaks JSON-RPC with the wallet app.
-keep class com.solana.mobilewalletadapter.** { *; }
-dontwarn com.solana.**

# No logs in release: every android.util.Log call is removed.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
