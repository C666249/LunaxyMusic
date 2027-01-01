import java.security.MessageDigest

plugins {
    id("com.android.application")
}

// Explicit playback freeze for this UI/recognition fix. Fail every build on baseline drift.
val verifyPlaybackChainLock by tasks.registering {
    val baseline = rootProject.file("tests/playback-chain-lock.json")
    inputs.file(baseline)
    inputs.dir("src/main/java")
    doLast {
        @Suppress("UNCHECKED_CAST")
        val entries = groovy.json.JsonSlurper().parse(baseline) as Map<String, String>
        entries.forEach { (key, expected) ->
            val parts = key.split('#', limit = 2)
            val source = rootProject.file(parts[0])
            var bytes = source.readBytes()
            if (parts.size == 2) {
                val text = source.readText().replace("\r\n", "\n")
                val declaration = Regex("(?:private|public|protected)\\s+(?:static\\s+)?[\\w<>]+\\s+" +
                        Regex.escape(parts[1]) + "\\(").find(text)
                    ?: error("Locked playback method missing: $key")
                val start = text.indexOf('{', declaration.range.first)
                var end = start + 1
                var depth = 1
                while (depth > 0 && end < text.length) {
                    when (text[end++]) { '{' -> depth++; '}' -> depth-- }
                }
                bytes = text.substring(start, end).toByteArray(Charsets.UTF_8)
            }
            val actual = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(actual == expected) { "Playback chain LOCK violation: $key" }
        }
        logger.lifecycle("Playback chain LOCK verified: ${entries.size} original files/methods")
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyPlaybackChainLock) }

android {
    namespace = "com.xingyu.music"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.xingyu.music.ambient"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1-ambient-experiment"
        testInstrumentationRunner = "com.xingyu.music.ambient.AmbientInstrumentation"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Modern Android playback engine. No Compose/JetBrains Compose dependency is used.
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
}


// Keep AGP's internal APK name intact for Android Studio install/run tasks, then export a
// traceable share-ready copy after assembly. Android Studio remains the supported build path.
val stableArtifactLabel = "Lunaxy-Ambient-Experiment"
tasks.matching { it.name == "assembleDebug" }.configureEach {
    doLast {
        val apkDir = project.layout.buildDirectory.dir("outputs/apk/debug").get().asFile
        val source = apkDir.resolve("app-debug.apk")
        if (source.isFile) source.copyTo(
            apkDir.resolve("$stableArtifactLabel-debug.apk"),
            overwrite = true
        )
    }
}

tasks.matching { it.name == "assembleRelease" }.configureEach {
    doLast {
        val apkDir = project.layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val source = listOf(apkDir.resolve("app-release.apk"), apkDir.resolve("app-release-unsigned.apk"))
            .firstOrNull { it.isFile }
        if (source != null) source.copyTo(
            apkDir.resolve("$stableArtifactLabel-release.apk"),
            overwrite = true
        )
    }
}
