import java.util.Base64
import java.util.Properties
import java.net.URI
import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun setting(name: String): String = System.getenv(name) ?: local.getProperty(name, "")
val endpoint = setting("SANNEOMEO_SUPABASE_URL").trimEnd('/')
val publicKey = setting("SANNEOMEO_PUBLIC_KEY")
require(endpoint.isEmpty() == publicKey.isEmpty())
if (endpoint.isNotEmpty()) {
    val uri = URI(endpoint)
    require(uri.scheme == "https" && uri.host != null && uri.path.isEmpty() && uri.userInfo == null && uri.query == null && uri.fragment == null)
    val anon = runCatching {
        val payload = String(Base64.getUrlDecoder().decode(publicKey.split('.')[1]))
        (JsonSlurper().parseText(payload) as Map<*, *>)["role"] == "anon"
    }.getOrDefault(false)
    require(publicKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+")) || (anon && publicKey.matches(Regex("[A-Za-z0-9_.-]+")))) {
        "Use a publishable or anon key only"
    }
}
android {
    namespace = "today.devlab.sanneomeo"
    compileSdk = 36
    defaultConfig {
        applicationId = "today.devlab.sanneomeo"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 24
        targetSdk = 36
        versionCode = setting("SANNEOMEO_VERSION_CODE").ifBlank { "5" }.toInt()
        versionName = "2.2.0"
        resValue("string", "admob_app_id", "ca-app-pub-9203871905829608~5884542482")
        buildConfigField("String", "SUPABASE_URL", "\"" + endpoint + "\"")
        buildConfigField("String", "PUBLIC_KEY", "\"" + publicKey + "\"")
    }
    signingConfigs {
        if (setting("SANNEOMEO_STORE_FILE").isNotBlank()) create("upload") {
            storeFile = file(setting("SANNEOMEO_STORE_FILE"))
            storePassword = setting("SANNEOMEO_STORE_PASSWORD").ifBlank {
                setting("SANNEOMEO_STORE_PASSWORD_FILE").takeIf { it.isNotBlank() }?.let { file(it).readText().trimEnd() }.orEmpty()
            }
            keyAlias = setting("SANNEOMEO_KEY_ALIAS")
            keyPassword = setting("SANNEOMEO_KEY_PASSWORD").ifBlank { storePassword.orEmpty() }
        }
    }
    buildTypes {
        debug {
            buildConfigField("String", "PASSPORT_AD_UNIT", "\"ca-app-pub-3940256099942544/1033173712\"")
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
            buildConfigField("String", "PASSPORT_AD_UNIT", "\"ca-app-pub-9203871905829608/5964433536\"")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.work:work-runtime:2.10.5")
    implementation("com.google.android.libraries.ads.mobile.sdk:ads-mobile-sdk:1.7.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}

val contentDir = layout.buildDirectory.dir("generated/trailAssets")
val generateContent by tasks.registering(Exec::class) {
    inputs.file(rootProject.file("../package-lock.json"))
    inputs.dir(rootProject.file("content"))
    inputs.dir(rootProject.file("../lib"))
    inputs.dir(rootProject.file("../data"))
    outputs.dir(contentDir)
    commandLine("node", rootProject.file("content/build.mjs"), contentDir.get().file("trail.json").asFile)
}
android.sourceSets["main"].assets.srcDir(contentDir)
tasks.named("preBuild").configure { dependsOn(generateContent) }
