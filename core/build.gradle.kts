plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    api(libs.okhttp)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.jaudiotagger)

    // Android 运行时自带 org.json；纯 JVM 侧只在编译期需要它，避免往 APK 里塞重复实现。
    compileOnly(libs.json)

    testImplementation(libs.junit)
    // core 的 org.json 是 compileOnly，测试 classpath 需要单独补一份实现。
    testImplementation(libs.json)
}
