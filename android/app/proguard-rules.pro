# Keep kotlinx.serialization generated serializers and descriptors.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.naituw.humaninloop.**$$serializer { *; }
-keepclassmembers class com.naituw.humaninloop.** {
    *** Companion;
}
-keepclasseswithmembers class com.naituw.humaninloop.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers @kotlinx.serialization.Serializable class com.naituw.humaninloop.** {
    public static *** INSTANCE;
}
-keepclassmembers enum com.naituw.humaninloop.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep WebView @JavascriptInterface bridge methods.
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep BouncyCastle lightweight crypto classes used for wire-v1 E2EE.
-keep class org.bouncycastle.math.ec.rfc7748.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn org.bouncycastle.**

# Keep HiveMQ MQTT client and embedded Netty reflection targets.
-keep class com.hivemq.client.** { *; }
-keep class io.netty.** { *; }
-dontwarn com.hivemq.client.**
-dontwarn io.netty.**
-dontwarn javax.naming.**
-dontwarn java.lang.management.**
-dontwarn sun.misc.Unsafe
-dontwarn org.slf4j.**
-dontwarn reactor.blockhound.**
-dontwarn org.reactivestreams.**
