# Tink (inside the Web Push library) names annotations that are not in the APK
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**
-keep class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite { *; }
