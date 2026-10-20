# The Anthropic SDK and OkHttp ship their own consumer rules under META-INF/proguard, and R8
# applies those automatically. Do not add `-keep class com.anthropic.** { *; }` here: it keeps
# the SDK's entire generated API surface and undoes the shrinking that makes this APK sane.

# JVM-only optional providers these libraries reference but Android never loads.
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# The SDK's OpenTelemetry tracing hooks reference AutoValue, a compile-time-only annotation.
-dontwarn com.google.auto.value.AutoValue
