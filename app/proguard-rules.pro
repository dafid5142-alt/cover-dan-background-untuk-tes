# metode yang dipanggil dari aplikasi.js lewat window.Android
-keepclassmembers class id.salinrupa.app.** {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface,SourceFile,LineNumberTable
