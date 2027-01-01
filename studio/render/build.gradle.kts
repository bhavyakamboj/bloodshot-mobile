plugins { id("com.android.library") }

// The engine, and the worker processes that draw with it. Its libraries come from engine/test/app-files.sh.
android {
    namespace = "studio.bloodshot.render"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 31; ndk { abiFilters += "arm64-v8a" } }
    buildFeatures { aidl = true }
}

dependencies { implementation(project(":core")) }
