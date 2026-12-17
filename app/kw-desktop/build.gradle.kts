import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

val appVersion: String = Regex("""versionName = "([^"]+)"""")
    .find(file("../kw-app/build.gradle.kts").readText())!!.groupValues[1]

dependencies {
    implementation(project(":kw"))
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    testImplementation(kotlin("test"))
}

tasks.test {
    dependsOn(syncModels, buildNative)
    systemProperty("compose.application.resources.dir", appResources.get().dir("common").asFile.path)
    for (p in listOf("kw.screenshots", "kw.width", "kw.height"))
        systemProperty(p, (findProperty(p) as String?) ?: "")
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    outputs.upToDateWhen { false }
}

val appResources = layout.buildDirectory.dir("appResources")

val syncModels by tasks.registering(Sync::class) {
    description = "Copies Kleurenwiezen binary weights from Android assets."
    from(file("../kw-app/src/main/assets/models")) { exclude("README.md") }
    into(appResources.map { it.dir("common/models") })
}

val buildNative by tasks.registering(CMakeJniLibrary::class) {
    description = "Builds the Kleurenwiezen C++ JNI library for this OS."
    sources.set(File(rootDir, "cpp"))
    extraSources.set(File(rootDir.parentFile, "cpp"))
    workDir.set(layout.buildDirectory.dir("cmake"))
    outputDir.set(appResources.map { it.dir("common/native") })
    cmake.set(provider { findCmake() })
    jniInclude.set(provider { findJniInclude() })
    target.set("kw_mobile")
    definitions.set(appResources.map {
        listOf("KW_JNI=ON", "KW_TESTS=OFF", "KW_JNI_OUT=${it.dir("common/native").asFile.path}")
    })
}

compose.desktop {
    application {
        mainClass = "com.cardtable.kw.desktop.MainKt"
        jvmArgs += listOf(
            "--enable-native-access=ALL-UNNAMED",
            "-XX:+UseSerialGC", "-Xms32m", "-Xmx512m",
            "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30",
            "-Dskiko.gpu.resourceCacheLimit=64M",
        )
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Kleurenwiezen"
            packageVersion = appVersion
            description = "Belgian Kleurenwiezen against strong bots"
            vendor = "CardTable"
            appResourcesRootDir.set(appResources)
            modules("jdk.unsupported")
            windows {
                menuGroup = "Kleurenwiezen"
                shortcut = true
                upgradeUuid = "c7a3e4d1-92b8-4c1f-a5e0-6d842f19b304"
            }
            macOS {
                appVersion.split(".").let { v ->
                    if (v[0] == "0") packageVersion = (listOf("1") + v.drop(1)).joinToString(".")
                }
                bundleID = "com.cardtable.kw.desktop"
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(syncModels, buildNative) }
