import java.util.Properties

// Signatures of hidden Android 13 classes, for compiling only. The real ones come from the device's framework.
plugins { `java-library` }

// Like the Android plugin: local.properties if there is one, then ANDROID_HOME.
val sdk = rootProject.file("local.properties").takeIf { it.exists() }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } }.getProperty("sdk.dir") }
    ?: System.getenv("ANDROID_HOME") ?: error("Set ANDROID_HOME, or sdk.dir in local.properties")

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
dependencies { compileOnly(files("$sdk/platforms/android-35/android.jar")) }
