# The activity obtains these models by class, using AndroidViewModelFactory.
-keepclassmembers class com.unoworld.compat.** extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# Keep the Kotlin serialization entry points for both the offline and live JSON formats.
-keep,allowoptimization @kotlinx.serialization.Serializable class com.unoworld.compat.** { *; }
-keep,allowoptimization class com.unoworld.compat.**$$serializer { *; }
-keep,allowoptimization class com.unoworld.compat.**$Companion { *; }
