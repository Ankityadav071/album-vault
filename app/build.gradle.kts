import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

fun signingProp(propKey: String, envKey: String): String? =
    keystoreProperties.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val releaseStorePath = signingProp("storeFile", "KEYSTORE_PATH")
val releaseStorePassword = signingProp("storePassword", "KEYSTORE_PASSWORD")
val releaseKeyAlias = signingProp("keyAlias", "KEY_ALIAS")
val releaseKeyPassword = signingProp("keyPassword", "KEY_PASSWORD")

val releaseSigningEntries = listOf(
    "storeFile / KEYSTORE_PATH" to releaseStorePath,
    "storePassword / KEYSTORE_PASSWORD" to releaseStorePassword,
    "keyAlias / KEY_ALIAS" to releaseKeyAlias,
    "keyPassword / KEY_PASSWORD" to releaseKeyPassword,
)
val anyReleaseSigningSet = releaseSigningEntries.any { it.second != null }
val releaseStoreFile: File? = if (anyReleaseSigningSet) {
    val missing = releaseSigningEntries.filter { it.second == null }.map { it.first }
    if (missing.isNotEmpty()) {
        throw GradleException(
            "Incomplete release signing configuration. Missing: ${missing.joinToString(", ")}. " +
                "Set all four values in keystore.properties or environment variables, or unset all four to skip release signing.",
        )
    }
    val resolved = rootProject.file(releaseStorePath!!)
    if (!resolved.isFile) {
        throw GradleException(
            "Release keystore file not found at: ${resolved.absolutePath} (from storeFile/KEYSTORE_PATH=\"$releaseStorePath\").",
        )
    }
    resolved
} else {
    null
}

android {
    namespace = "com.personal.albumvault"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.personal.albumvault"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseStoreFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-process:2.8.6")

    // Offline-only local media playback (deliberately excludes media3-datasource-okhttp)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    implementation("androidx.biometric:biometric:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

fun registerManifestAuditTask(
    taskName: String,
    variantLabel: String,
    dependsOnTask: String,
    manifestFileProvider: org.gradle.api.provider.Provider<org.gradle.api.file.RegularFile>,
) {
    tasks.register(taskName) {
        group = "verification"
        description = "Fails the build if forbidden permissions or allowBackup!=false appear in the merged $variantLabel manifest."
        dependsOn(dependsOnTask)
        inputs.file(manifestFileProvider)

        doLast {
            val manifestFile = manifestFileProvider.get().asFile
            if (!manifestFile.exists()) {
                throw GradleException("Merged $variantLabel manifest not found at: ${manifestFile.absolutePath}")
            }

            val androidNs = "http://schemas.android.com/apk/res/android"
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            val doc = factory.newDocumentBuilder().parse(manifestFile)

            val forbiddenExact = setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "com.google.android.gms.permission.AD_ID",
                "android.permission.AD_ID",
                "android.permission.MANAGE_EXTERNAL_STORAGE",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.POST_NOTIFICATIONS",
            )

            val violations = mutableListOf<String>()
            val foundPermissions = mutableListOf<String>()

            for (tag in listOf("uses-permission", "uses-permission-sdk-23")) {
                val nodes = doc.getElementsByTagName(tag)
                for (i in 0 until nodes.length) {
                    val elem = nodes.item(i) as? Element ?: continue
                    val permName = elem.getAttributeNS(androidNs, "name")
                        .ifEmpty { elem.getAttribute("android:name") }
                    if (permName.isNotEmpty()) {
                        foundPermissions.add(permName)
                    }
                    val isForbidden = permName in forbiddenExact ||
                        permName.endsWith(".AD_ID") ||
                        permName.startsWith("android.permission.FOREGROUND_SERVICE_")
                    if (isForbidden) {
                        violations.add("Forbidden permission in <$tag>: $permName")
                    }
                }
            }

            val appNodes = doc.getElementsByTagName("application")
            if (appNodes.length == 0) {
                violations.add("Missing <application> element in merged $variantLabel manifest")
            } else {
                val appElem = appNodes.item(0) as Element
                val allowBackup = appElem.getAttributeNS(androidNs, "allowBackup")
                    .ifEmpty { appElem.getAttribute("android:allowBackup") }
                if (allowBackup != "false") {
                    violations.add("android:allowBackup must be \"false\", found: \"$allowBackup\"")
                }
            }

            if (violations.isNotEmpty()) {
                throw GradleException(
                    "Merged $variantLabel manifest audit FAILED:\n" + violations.joinToString("\n") { " - $it" },
                )
            }

            logger.lifecycle(
                "Merged $variantLabel manifest audit PASSED. allowBackup=false, permissions=${foundPermissions.sorted()}",
            )
        }
    }
}

registerManifestAuditTask(
    taskName = "auditMergedManifest",
    variantLabel = "debug",
    dependsOnTask = "processDebugManifest",
    manifestFileProvider = layout.buildDirectory.file(
        "intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml",
    ),
)

registerManifestAuditTask(
    taskName = "auditMergedReleaseManifest",
    variantLabel = "release",
    dependsOnTask = "processReleaseManifest",
    manifestFileProvider = layout.buildDirectory.file(
        "intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml",
    ),
)
