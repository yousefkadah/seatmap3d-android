# The host page calls this bridge method from JavaScript on WebViews without WebMessageListener.
-keepclassmembers class com.seatmap3d.** {
  @android.webkit.JavascriptInterface <methods>;
}
