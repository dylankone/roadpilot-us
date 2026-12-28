# RoadPilot US Proguard Rules
-keepattributes *Annotation*
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class com.roadpilot.us.domain.model.** { *; }
