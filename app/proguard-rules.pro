# Keep OkHttp WebSocket classes
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }

# Keep LA2NG models & data serialization
-keep class com.la2nglive.translator.model.** { *; }
-keep class com.la2nglive.translator.data.** { *; }
