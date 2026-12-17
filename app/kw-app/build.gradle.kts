plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseKeystore = System.getenv("KW_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "com.cardtable.kw.app"
    compileSdk = 37
    ndkVersion = "30.0.16138531"

    defaultConfig {
        applicationId = "com.cardtable.kw"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        val abis = (providers.gradleProperty("kw.abi").orNull ?: "arm64-v8a")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }
        ndk { abiFilters += abis }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DKW_JNI=ON", "-DKW_TESTS=OFF")
                cppFlags += listOf("-std=c++17", "-O3")
            }
        }
    }

    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = releaseKeystore
            storePassword = System.getenv("KW_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KW_KEY_ALIAS")
            keyPassword = System.getenv("KW_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    externalNativeBuild {
        cmake {
            path = file("../cpp/CMakeLists.txt")
        }
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":kw"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
