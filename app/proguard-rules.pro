# BT Documents — R8 / ProGuard rules.
# kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.btcompany.btdocuments.** {
    *** Companion;
}
-keepclasseswithmembers class com.btcompany.btdocuments.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.btcompany.btdocuments.**$$serializer { *; }

# Keep line numbers for readable crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
