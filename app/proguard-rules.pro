# kotlinx.serialization – modele JSON
-keepclassmembers class pl.heroicbass.launcher.** { *** Companion; }
-keep,includedescriptorclasses class pl.heroicbass.launcher.**$$serializer { *; }
-keepclasseswithmembers class pl.heroicbass.launcher.** { kotlinx.serialization.KSerializer serializer(...); }
# commons-compress / xz – opcjonalne zależności
-dontwarn org.apache.commons.compress.**
-dontwarn org.brotli.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
