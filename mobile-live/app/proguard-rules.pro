# Called from native code by name.
-keepclasseswithmembernames class * { native <methods>; }

# Gson reads these by reflection.
-keep class com.nothingbutnet.live.data.remote.** { *; }
-keepattributes Signature, *Annotation*

# Retrofit keeps its generic return types.
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# Stored as JSON inside Room.
-keep class com.nothingbutnet.live.data.local.StoredShot { *; }
