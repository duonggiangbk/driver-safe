# Keep line numbers for readable crash stack traces (use mapping.txt to retrace).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ViewModels created via ViewModelProvider default factory (reflection on constructor).
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Custom views inflated from XML.
-keepclassmembers class * extends android.view.View {
    <init>(android.content.Context);
    <init>(android.content.Context, android.util.AttributeSet);
    <init>(android.content.Context, android.util.AttributeSet, int);
}

# Android Auto / Car App Library entry points.
-keep class * extends androidx.car.app.CarAppService { <init>(); }
-keep class * extends androidx.car.app.Session
-keep class * extends androidx.car.app.Screen
