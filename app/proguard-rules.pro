# -----------------------------------------------------------------------
# Gson
# -----------------------------------------------------------------------

# Required for TypeToken generic type resolution at runtime (used in SourceCookieJar)
-keepattributes Signature
-keepattributes *Annotation*

# Keep Gson's own internals
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Marketplace models deserialized by Gson through reflection. Keep their class
# identities, fields, and constructors stable for the current repo formats.
-keep class com.twkevinzhang.marketplace.data.RepoMetadata { *; }
-keep class com.twkevinzhang.marketplace.data.RemoteExtensionDto { *; }
-keep class com.twkevinzhang.marketplace.data.RemoteSourceDto { *; }

# SerializableCookie — serialized to/from SharedPreferences with TypeToken<List<...>>
-keepclassmembers class com.twkevinzhang.newshub.auth.SourceCookieJar$StoredCookie { *; }

# AIDL descriptors and callback stubs cross the isolated-process Binder boundary.
-keep class com.twkevinzhang.extension_api.** { *; }
-keep interface com.twkevinzhang.extension_api.** { *; }

# CommentRes — deserialized from Gamer API JSON response
-keepclassmembers class com.twkevinzhang.gamer_api.parser.CommentListParser$CommentRes { *; }

# -----------------------------------------------------------------------
# OkHttp: suppress warnings for optional platform-specific TLS providers
# (BouncyCastle, Conscrypt, OpenJSSE are not present on Android)
# -----------------------------------------------------------------------
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# -----------------------------------------------------------------------
# Debugging: preserve stack trace line numbers in release builds
# -----------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
