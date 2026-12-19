plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20"
}
val parallelInstall = providers.gradleProperty("adfreeParallelInstall").orNull == "true"

android {
    namespace = "de.adfreeassist"
    compileSdk = 36
    defaultConfig {
        applicationId = if (parallelInstall) "de.adfreeassist.parallel" else "de.adfreeassist"
        resValue("string", "app_name", if (parallelInstall) "AdFree Assist Plus" else "AdFree Assist")
        minSdk = 29
        targetSdk = 36
        versionCode = 12
        versionName = "1.11"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    testImplementation("junit:junit:4.13.2")
}
