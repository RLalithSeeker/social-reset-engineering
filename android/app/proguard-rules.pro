-keepattributes *Annotation*, InnerClasses
-dontwarn kotlinx.serialization.**
-keepclassmembers class ** {
    @kotlinx.serialization.SerialName <fields>;
}
# Line numbers make a problem report readable; the mapping file of the build gives the names back.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute x
