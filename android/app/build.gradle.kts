plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// The publisher owns the release key. Never store key material in this repo.
val releaseKeyFile = providers.environmentVariable("AERI_KEYSTORE").orNull
val releaseStorePassword = providers.environmentVariable("AERI_STORE_PASSWORD").orNull
val releaseAlias = providers.environmentVariable("AERI_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("AERI_KEY_PASSWORD").orNull
val signingValues = listOf(releaseKeyFile, releaseStorePassword, releaseAlias, releaseKeyPassword)
require(signingValues.all { it.isNullOrBlank() } || signingValues.all { !it.isNullOrBlank() }) {
    "Provide all AERI release signing variables or leave all unset."
}
val hasReleaseKey = signingValues.all { !it.isNullOrBlank() }

android {
    namespace = "dev.byan.aeri"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.byan.aeri"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Set only with explicit permission to deliver Aeri's original YTM search responses.
        resValue("string", "authorized_ytm_search_url", providers.environmentVariable("AERI_AUTHORIZED_YTM_SEARCH_URL").orNull ?: "")
        resValue("string", "cloud_server_url", providers.environmentVariable("AERI_CLOUD_URL").orNull?.takeIf { it.isNotBlank() } ?: "https://aeri-library-sync.oso36676.workers.dev")
    }
    if (hasReleaseKey) {
        signingConfigs {
            create("publisherRelease") {
                storeFile = file(requireNotNull(releaseKeyFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
        buildTypes.getByName("release") {
            signingConfig = signingConfigs.getByName("publisherRelease")
        }
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    sourceSets.getByName("main").assets.srcDir("../../assets/fonts")
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.8.0")
    implementation("androidx.media3:media3-exoplayer-dash:1.8.0")
    implementation("androidx.media3:media3-datasource-okhttp:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.08.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
