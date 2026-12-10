plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.classroom32.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.classroom32.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    defaultConfig.buildConfigField("boolean", "AI_AVAILABLE", "true")

    buildTypes {
        release {
            isMinifyEnabled = true
            isDebuggable = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    // User-editable syllabus / question files live in <repo>/content and are bundled as assets.
    sourceSets.getByName("main").assets.srcDir("../../content")

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

// ---------------------------------------------------------------------------
// Approved dependency list (see docs/dependencies.md). Keep this short.
// ---------------------------------------------------------------------------
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// ---------------------------------------------------------------------------
// Security gates (blueprint S01, S17, section 8). Run in CI after the APKs build.
// ---------------------------------------------------------------------------
val forbiddenPermissions = setOf(
    "MANAGE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
    "READ_CONTACTS", "WRITE_CONTACTS", "READ_CALL_LOG", "WRITE_CALL_LOG",
    "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION",
    "ACCESS_BACKGROUND_LOCATION", "RECORD_AUDIO", "CAMERA", "BIND_ACCESSIBILITY_SERVICE",
    "QUERY_ALL_PACKAGES", "SYSTEM_ALERT_WINDOW", "BIND_DEVICE_ADMIN",
    "BIND_NOTIFICATION_LISTENER_SERVICE", "BIND_VPN_SERVICE", "READ_CALENDAR", "WRITE_CALENDAR",
    "PACKAGE_USAGE_STATS", "GET_ACCOUNTS", "READ_PHONE_STATE", "READ_PHONE_NUMBERS"
)
// POST_NOTIFICATIONS (asked only when reminders are turned on) and RECEIVE_BOOT_COMPLETED (reschedule the bell).
val allowedPermissions = setOf("USE_BIOMETRIC", "USE_FINGERPRINT", "POST_NOTIFICATIONS", "RECEIVE_BOOT_COMPLETED", "INTERNET")

fun verifyManifest(label: String, text: String, online: Boolean): List<String> {
    val problems = mutableListOf<String>()
    val permRegex = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"")
    val perms = permRegex.findAll(text).map { it.groupValues[1] }.toList()
    for (p in perms) {
        val simple = p.substringAfterLast('.')
        if (simple in forbiddenPermissions || simple.startsWith("READ_MEDIA_")) {
            problems += "$label: forbidden permission $p"
        } else if (simple == "INTERNET") {
            if (!online) problems += "$label: INTERNET permission is not expected here"
        } else if (simple !in allowedPermissions && !simple.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")) {
            problems += "$label: unexpected permission $p (add to the allowlist only after review)"
        }
    }
    val componentRegex = Regex("<(activity|activity-alias|service|receiver|provider)\\b[^>]*>")
    for (m in componentRegex.findAll(text)) {
        val tag = m.value
        val name = Regex("android:name=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: "?"
        val exported = Regex("android:exported=\"([^\"]+)\"").find(tag)?.groupValues?.get(1)
        if (exported == "true" && !name.endsWith("MainActivity")) {
            problems += "$label: exported component $name"
        }
    }
    val appTag = Regex("<application\\b[^>]*>").find(text)?.value ?: ""
    if (!appTag.contains("android:allowBackup=\"false\"")) problems += "$label: allowBackup is not false"
    if (appTag.contains("android:usesCleartextTraffic=\"true\"")) problems += "$label: cleartext traffic enabled"
    if (appTag.contains("android:debuggable=\"true\"") && label.contains("release", ignoreCase = true)) {
        problems += "$label: release build is debuggable"
    }
    if (text.contains("android.accessibilityservice")) problems += "$label: accessibility service declared"
    return problems
}

tasks.register("checkManifests") {
    group = "verification"
    description = "Fails if a merged manifest has forbidden permissions, exported components, or backup enabled."
    dependsOn("processDebugManifest")
    doLast {
        val problems = mutableListOf<String>()
        listOf("debug" to true).forEach { (variant, online) ->
            val dir = layout.buildDirectory.dir("intermediates/merged_manifests/$variant").get().asFile
            val file = dir.walkTopDown().firstOrNull { it.name == "AndroidManifest.xml" }
                ?: throw GradleException("Merged manifest not found for $variant under $dir")
            val text = file.readText()
            problems += verifyManifest(variant, text, online)
            val perms = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toSortedSet()
            val out = layout.buildDirectory.file("reports/permissions-$variant.txt").get().asFile
            out.parentFile.mkdirs()
            out.writeText(perms.joinToString("\n"))
            println("[$variant] permissions: " + (if (perms.isEmpty()) "(none)" else perms.joinToString(", ")))
        }
        if (problems.isNotEmpty()) throw GradleException("Manifest gate failed:\n" + problems.joinToString("\n"))
        println("Manifest gate passed.")
    }
}

// Used by CI to prove the checker rejects a deliberately bad manifest and accepts a good one.
tasks.register("checkManifestFile") {
    group = "verification"
    doLast {
        val path = findProperty("manifestFile")?.toString() ?: throw GradleException("-PmanifestFile=... is required")
        val online = findProperty("manifestOnline")?.toString() == "true"
        val problems = verifyManifest("fixture", rootProject.file(path).readText(), online)
        if (problems.isNotEmpty()) throw GradleException("Manifest gate failed:\n" + problems.joinToString("\n"))
        println("Fixture manifest passed.")
    }
}

tasks.register("checkDependencies") {
    group = "verification"
    description = "Fails if the runtime classpath contains a dependency group outside the approved list."
    doLast {
        val allowedPrefixes = listOf("androidx.")
        val allowedGroups = setOf("org.jetbrains.kotlin", "org.jetbrains.kotlinx", "org.jetbrains", "com.google.guava")
        val bad = sortedSetOf<String>()
        listOf("debugRuntimeClasspath").forEach { name ->
            val lines = sortedSetOf<String>()
            configurations.getByName(name).resolvedConfiguration.resolvedArtifacts.forEach { a ->
                val id = a.moduleVersion.id
                val line = "${id.group}:${id.name}:${id.version}"
                lines += line
                val ok = allowedGroups.contains(id.group) || allowedPrefixes.any { id.group.startsWith(it) }
                if (!ok) bad += "$name -> $line"
            }
            val out = layout.buildDirectory.file("reports/dependencies-$name.txt").get().asFile
            out.parentFile.mkdirs()
            out.writeText(lines.joinToString("\n"))
        }
        if (bad.isNotEmpty()) throw GradleException("Dependency gate failed. Not on the approved list:\n" + bad.joinToString("\n"))
        println("Dependency gate passed.")
    }
}
