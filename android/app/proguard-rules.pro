# Keep JNI native methods and entry class for liborbitalcatch.so
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.orbitalcatch.boosterlander.NativeSimulation { *; }
