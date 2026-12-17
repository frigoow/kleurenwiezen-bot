plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    androidLibrary {
        namespace = "com.cardtable.kw"
        compileSdk = 37
        minSdk = 26
        withHostTestBuilder {}
    }
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":platform"))
        }
        androidMain {
            kotlin.srcDir("src/jvmShared/kotlin")
            dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0") }
        }
        val desktopMain by getting {
            kotlin.srcDir("src/jvmShared/kotlin")
            dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0") }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.matching { it.name == "desktopTest" }.configureEach {
    dependsOn(":kw-desktop:buildNative", ":kw-desktop:syncModels")
    (this as Test).systemProperty("kw.resources", rootProject.file("kw-desktop/build/appResources/common").path)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
