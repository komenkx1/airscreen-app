# RPiPlay Integration Guide via JNI

## Overview

Panduan ini akan membantu integrate RPiPlay (C library) ke Android app via JNI.

## Prerequisites

1. Android NDK installed
2. CMake installed
3. Git

## Step 1: Clone RPiPlay

```bash
cd android/app/src/main
mkdir jni
cd jni
git clone https://github.com/FD-/RPiPlay.git
cd RPiPlay
git submodule update --init --recursive
```

## Step 2: Create CMakeLists.txt

Create `android/app/src/main/jni/CMakeLists.txt`:

```cmake
cmake_minimum_required(VERSION 3.18.1)
project(airplay_native)

# Set C++ standard
set(CMAKE_CXX_STANDARD 14)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Add RPiPlay source
add_subdirectory(RPiPlay)

# Create our JNI wrapper library
add_library(
    airplay_jni
    SHARED
    airplay_jni.cpp
)

# Link RPiPlay
target_link_libraries(
    airplay_jni
    rpiplay
    log
)
```

## Step 3: Create JNI Wrapper

Create `android/app/src/main/jni/airplay_jni.cpp`:

```cpp
#include <jni.h>
#include <android/log.h>
#include <string>

#define LOG_TAG "AirPlayJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

extern "C" {

// Initialize AirPlay receiver
JNIEXPORT jlong JNICALL
Java_com_airscreen_receiver_NativeAirPlayReceiver_nativeInit(
    JNIEnv* env,
    jobject thiz,
    jstring deviceName,
    jint port
) {
    const char* name = env->GetStringUTFChars(deviceName, nullptr);
    LOGI("Initializing AirPlay receiver: %s on port %d", name, port);
    
    // TODO: Initialize RPiPlay here
    // void* receiver = rpiplay_init(name, port);
    
    env->ReleaseStringUTFChars(deviceName, name);
    return 0; // Return pointer to receiver instance
}

// Start receiver
JNIEXPORT jboolean JNICALL
Java_com_airscreen_receiver_NativeAirPlayReceiver_nativeStart(
    JNIEnv* env,
    jobject thiz,
    jlong receiverPtr
) {
    LOGI("Starting AirPlay receiver");
    // TODO: Start RPiPlay
    // return rpiplay_start((void*)receiverPtr);
    return JNI_TRUE;
}

// Stop receiver
JNIEXPORT void JNICALL
Java_com_airscreen_receiver_NativeAirPlayReceiver_nativeStop(
    JNIEnv* env,
    jobject thiz,
    jlong receiverPtr
) {
    LOGI("Stopping AirPlay receiver");
    // TODO: Stop RPiPlay
    // rpiplay_stop((void*)receiverPtr);
}

// Cleanup
JNIEXPORT void JNICALL
Java_com_airscreen_receiver_NativeAirPlayReceiver_nativeDestroy(
    JNIEnv* env,
    jobject thiz,
    jlong receiverPtr
) {
    LOGI("Destroying AirPlay receiver");
    // TODO: Cleanup RPiPlay
    // rpiplay_destroy((void*)receiverPtr);
}

} // extern "C"
```

## Step 4: Create Kotlin Wrapper

Create `modules/airplay-receiver/android/src/main/java/com/airscreen/receiver/NativeAirPlayReceiver.kt`:

```kotlin
package com.airscreen.receiver

import android.util.Log

class NativeAirPlayReceiver(
    private val deviceName: String,
    private val port: Int = 7000
) {
    companion object {
        private const val TAG = "NativeAirPlayReceiver"
        
        init {
            try {
                System.loadLibrary("airplay_jni")
                Log.d(TAG, "Native library loaded successfully")
            } catch (e: UnsatisfiedLinkError) {
                Log.e(TAG, "Failed to load native library", e)
            }
        }
    }
    
    private var receiverPtr: Long = 0
    
    fun initialize(): Boolean {
        return try {
            receiverPtr = nativeInit(deviceName, port)
            receiverPtr != 0L
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize", e)
            false
        }
    }
    
    fun start(): Boolean {
        return try {
            nativeStart(receiverPtr)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start", e)
            false
        }
    }
    
    fun stop() {
        try {
            nativeStop(receiverPtr)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop", e)
        }
    }
    
    fun destroy() {
        try {
            nativeDestroy(receiverPtr)
            receiverPtr = 0
        } catch (e: Exception) {
            Log.e(TAG, "Failed to destroy", e)
        }
    }
    
    // Native methods
    private external fun nativeInit(deviceName: String, port: Int): Long
    private external fun nativeStart(receiverPtr: Long): Boolean
    private external fun nativeStop(receiverPtr: Long)
    private external fun nativeDestroy(receiverPtr: Long)
}
```

## Step 5: Update build.gradle

Add to `android/app/build.gradle`:

```groovy
android {
    // ... existing config ...
    
    defaultConfig {
        // ... existing config ...
        
        externalNativeBuild {
            cmake {
                cppFlags "-std=c++14"
                arguments "-DANDROID_STL=c++_shared"
            }
        }
        
        ndk {
            abiFilters 'arm64-v8a', 'armeabi-v7a', 'x86_64'
        }
    }
    
    externalNativeBuild {
        cmake {
            path "src/main/jni/CMakeLists.txt"
            version "3.18.1"
        }
    }
}
```

## Step 6: Build

```bash
cd android
./gradlew assembleDebug
```

## Troubleshooting

### Issue: CMake not found
```bash
# Install via Android Studio SDK Manager
# Or via command line:
sdkmanager "cmake;3.18.1"
```

### Issue: NDK not found
```bash
# Install via Android Studio SDK Manager
# Or set in local.properties:
ndk.dir=/path/to/ndk
```

### Issue: Library not loading
Check logcat:
```bash
adb logcat | grep "airplay_jni"
```

## Next Steps

1. Study RPiPlay API
2. Implement proper initialization
3. Handle video/audio callbacks
4. Integrate dengan Surface untuk rendering
5. Test dengan Mac

## Resources

- [RPiPlay GitHub](https://github.com/FD-/RPiPlay)
- [Android NDK Guide](https://developer.android.com/ndk/guides)
- [JNI Tips](https://developer.android.com/training/articles/perf-jni)

## Notes

- RPiPlay uses GStreamer for video decoding
- May need to compile GStreamer for Android
- Alternative: Use Android MediaCodec instead of GStreamer
- This is a complex integration, expect 1-2 weeks of work

## Simpler Alternative

Instead of full RPiPlay integration, consider:
1. Port only the authentication/protocol parts
2. Use Android's native MediaCodec for video
3. This reduces dependencies significantly

Would you like me to create a guide for the simpler approach?
