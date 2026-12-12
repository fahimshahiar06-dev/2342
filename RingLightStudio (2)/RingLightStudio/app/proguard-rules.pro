# Only used if you turn on minification.
-keep class com.ringlight.studio.script.RingBridge { *; }
-keep class rikka.shizuku.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature
-keep,includedescriptorclasses class com.ringlight.studio.**$$serializer { *; }
-keepclassmembers class com.ringlight.studio.** { *** Companion; }
