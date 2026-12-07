plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "hiero.kirin"
    compileSdk = 35

    defaultConfig {
        applicationId = "hiero.kirin"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    // Release builds are signed with the key in KIRIN_KEYSTORE (a .jks file) and KIRIN_KEYSTORE_PASSWORD, taken from the environment
    // or ~/.gradle/gradle.properties. One key for every release lets a new APK install over the old one. Without it: the debug key.
    fun secret(name: String) = providers.environmentVariable(name).orElse(providers.gradleProperty(name)).orNull
    val keystore = secret("KIRIN_KEYSTORE")
    val keystorePassword = secret("KIRIN_KEYSTORE_PASSWORD")
    if (keystore != null && keystorePassword != null) signingConfigs.create("release") {
        storeFile = file(keystore)
        storePassword = keystorePassword
        keyAlias = "kirin"
        keyPassword = keystorePassword
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    compileOnly(project(":stubs"))
    testImplementation("junit:junit:4.13.2")
}
