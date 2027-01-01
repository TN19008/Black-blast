buildscript {
    repositories {
        maven { setUrl("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        // Resolve KSP from Maven Central (mirrored) instead of the plugin portal,
        // which is frequently rate-limited on shared CI runners.
        classpath("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.1.20-1.0.31")
    }
}

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    id("com.google.devtools.ksp") apply false
}
