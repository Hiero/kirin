import java.util.Properties

// Signatures of hidden Android 13 classes, for compiling only. The real ones come from the device's framework.
plugins { `java-library` }

val sdk = Properties().apply { rootProject.file("local.properties").inputStream().use { load(it) } }.getProperty("sdk.dir")

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
dependencies { compileOnly(files("$sdk/platforms/android-35/android.jar")) }
