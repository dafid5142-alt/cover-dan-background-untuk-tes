# LogCam tidak memakai library pihak ketiga dan tidak memakai reflection.
# Aturan bawaan (proguard-android-optimize.txt) sudah cukup.
-keep class com.logcam.lite.** extends android.view.View {
    <init>(android.content.Context, android.util.AttributeSet);
}
