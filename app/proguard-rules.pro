# Libraries used here ship their own consumer rules.

# Optional JPEG 2000 decoder of pdfbox-android. Not used: only text is read.
-dontwarn com.gemalto.jp2.**

# Native code looks these up by name.
-keep class ai.onnxruntime.** { *; }
