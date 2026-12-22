plugins { id("com.android.library") }
android {
    namespace = "dev.byan.aeri.compat"
    compileSdk = 35
    defaultConfig { minSdk = 26; consumerProguardFiles("consumer-rules.pro") }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets.getByName("main").assets.srcDir("../../assets")
}

// Google consent UI for official YouTube Data API access only.
dependencies { implementation("com.google.android.gms:play-services-auth:22.0.0") }
