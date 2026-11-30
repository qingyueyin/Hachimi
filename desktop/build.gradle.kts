import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
}

// 与 :app 的 appVersion 对齐；桌面壳目前只产 app-image，版本号用于窗口与 jpackage 元数据。
val appVersion = "1.2.1"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

// 版本号只在这里定义一次，生成常量供 UI 读取。
val generateBuildInfo = tasks.register("generateBuildInfo") {
    val version = appVersion
    val outputDir = layout.buildDirectory.dir("generated/buildInfo/kotlin")
    outputs.dir(outputDir)
    inputs.property("version", version)
    doLast {
        val packageDir = outputDir.get().dir("com/qing/hachimi/desktop").asFile
        packageDir.mkdirs()
        packageDir.resolve("BuildInfo.kt").writeText(
            "package com.qing.hachimi.desktop\n\ninternal const val APP_VERSION = \"" +
                version + "\"\n"
        )
    }
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(generateBuildInfo)
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // :core 的 API 层用 org.json，Android 侧由系统提供；桌面运行时必须自带一份。
    implementation(libs.json)
    // 二维码在本机生成（:core 不产图片），只用到纯 Java 的 core 模块。
    implementation(libs.zxing.core)
    // 登录态 DPAPI 加密 + 任务栏进度（ITaskbarList3）需要调 Windows 原生接口。
    implementation(libs.jna.platform)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.kotlinx.coroutines.test)
}

compose.desktop {
    application {
        mainClass = "com.qing.hachimi.desktop.MainKt"
        // 命令行实验入口要能在 UTF-8 终端里直接读输出
        jvmArgs += listOf("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")

        nativeDistributions {
            packageName = "Hachimi"
            packageVersion = appVersion
            description = "Hachimi 桌面版"
            vendor = "Hachimi"
            windows {
                iconFile.set(project.file("icons/hachimi.ico"))
            }
        }
    }
}

/**
 * 免安装 zip：解压即用，数据仍在 %APPDATA%\Hachimi。
 * 运行：./gradlew :desktop:packageZip
 */
tasks.register<Zip>("packageZip") {
    dependsOn("createDistributable")
    val appImage = layout.buildDirectory.dir("compose/binaries/main/app/Hachimi")
    into("Hachimi") { from(appImage) }
    from(layout.projectDirectory.file("README.md")) {
        into("Hachimi")
    }
    archiveFileName.set("Hachimi-$appVersion-windows-x64.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
}

/**
 * msi 安装包（开始菜单快捷方式 + 卸载入口，per-user 安装）。
 * WiX Toolset v3 由 Compose 插件自动下载到 build/wix311；系统里装过 WiX 的话也认 PATH / WIX。
 * 运行：./gradlew :desktop:packageMsi
 */
tasks.register<Exec>("packageMsi") {
    group = "distribution"
    description = "用 jpackage 打 msi（WiX 用 Compose 插件下载的那份）"
    dependsOn("createDistributable")
    val appImage = layout.buildDirectory.dir("compose/binaries/main/app/Hachimi").get().asFile
    val destDir = layout.buildDirectory.dir("distributions").get().asFile
    // Compose 插件把 WiX 下到根项目 build/wix311；在配置阶段取好，避免 doFirst 里碰 project。
    val bundledWix = rootProject.layout.buildDirectory.dir("wix311").get().asFile
    doFirst {
        val candidates = buildList {
            add(bundledWix)
            System.getenv("WIX")?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
            add(File("C:\\Program Files (x86)\\WiX Toolset v3.11\\bin"))
            System.getenv("PATH").orEmpty().split(File.pathSeparator)
                .filter { it.isNotBlank() }
                .forEach { add(File(it)) }
        }
        val wixHome = candidates.firstOrNull {
            File(it, "candle.exe").isFile && File(it, "light.exe").isFile
        } ?: throw GradleException(
            "没有找到 WiX Toolset v3（candle.exe / light.exe）。\n" +
                "先跑一次 ./gradlew :desktop:createDistributable 让插件把 WiX 下到 build/wix311，" +
                "或者自己装 WiX 后重试；只要免安装包就用 :desktop:packageZip。",
        )
        environment("PATH", wixHome.absolutePath + File.pathSeparator + System.getenv("PATH"))
        destDir.mkdirs()
    }
    val jpackage = File(System.getProperty("java.home"), "bin/jpackage.exe").absolutePath
    commandLine(
        jpackage,
        "--type", "msi",
        "--app-image", appImage.absolutePath,
        "--name", "Hachimi",
        "--app-version", appVersion,
        "--win-menu",
        "--win-menu-group", "Hachimi",
        "--win-shortcut",
        "--win-per-user-install",
        "--win-upgrade-uuid", "3f2f7c1e-9a5b-4c8d-8f1a-2b6d4e9c7a10",
        "--dest", destDir.absolutePath,
    )
}
