plugins { kotlin("jvm"); kotlin("plugin.serialization") }

// Plain Kotlin on purpose: an iOS app could share it (research R13). Android parts live in app and render.
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation(kotlin("test-junit"))
}
kotlin { jvmToolchain(21); compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
java { targetCompatibility = JavaVersion.VERSION_17 }
tasks.test {
    // The tests edit real films with the real engine. BLOODSHOT_PROJECT names its timeline tool.
    val tool = System.getenv("BLOODSHOT_PROJECT")
    inputs.property("tool", tool ?: "")
    doFirst { require(tool != null) { "Set BLOODSHOT_PROJECT to a desktop build of the timeline tool (engine/test/unit.sh makes one)" } }
}
