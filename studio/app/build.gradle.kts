plugins { id("com.android.application") }

// M0 feasibility test app, with the engine and LGPL FFmpeg from engine/test/app-files.sh.
android {
    namespace = "studio.bloodshot.m0"
    compileSdk = 36
    defaultConfig {
        applicationId = "studio.bloodshot.m0"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "m0-" + (System.getenv("GITHUB_SHA")?.take(7) ?: "local")
        ndk { abiFilters += "arm64-v8a" }
    }
    // FFmpeg and some tests run as separate programs, which Android only allows from the unpacked library folder.
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/*.so" } }
}
