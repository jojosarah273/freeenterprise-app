import java.util.Properties

// Release signing. keystore.properties is git-ignored; without it the release
// build falls back to the debug key so the project still builds for others.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
val hasReleaseKeystore = keystorePropsFile.exists() &&
    keystoreProps.getProperty("storeFile")?.let { file(it).exists() } == true

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.chaquo.python")
}

android {
    namespace = "com.freeenterprise.app"
    compileSdk = 34
    ndkVersion = "21.4.7075529"

    defaultConfig {
        applicationId = "com.freeenterprise.app"
        minSdk = 24
        targetSdk = 34
        // versionCode must only ever increase (Android uses it for upgrades).
        // versionName is the PUBLIC number: the first public release is 0.1.0,
        // even though internal development reached 1.9.0 (see RELEASING.md).
        //
        // A test build can override both without editing this file, so a hand-built
        // APK is identifiable and can install over the published one:
        //   ./gradlew :app:assembleRelease -PfeVersionCode=56 -PfeVersionName=0.1.25-dev.1929
        versionCode = (project.findProperty("feVersionCode") as String?)?.toInt() ?: 61
        versionName = (project.findProperty("feVersionName") as String?) ?: "0.2.3-beta"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    externalNativeBuild {
        ndkBuild {
            path = file("src/main/cpp/Android.mk")
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // A dev build installs beside the public app instead of replacing it:
            // its own application id and debug signature, and a -dev marker in the
            // version string (which the hint box shows). Nothing about the release
            // build changes, and the public app is never touched.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

chaquopy {
    defaultConfig {
        version = "3.11"
    }
    sourceSets {
        getByName("main") {
            srcDir("src/main/python")
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("com.google.android.material:material:1.12.0")
}