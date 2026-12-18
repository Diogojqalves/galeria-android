# Add project specific ProGuard rules here.

# ViewModels are created reflectively by the default factory (AndroidX also ships rules for this).
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}
# Keep line numbers for readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
