import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Release signing lives outside the repo: a properties file with storeFile, storePasswordFile and
// keyAlias (default ~/.config/struk-seeker/keystore.properties, or -PstrukKeystoreProperties=<path>).
// Without it `assembleRelease` gives an unsigned APK.
val keystoreProps = Properties().apply {
    val f = file(
        providers.gradleProperty("strukKeystoreProperties").orNull
            ?: "${System.getProperty("user.home")}/.config/struk-seeker/keystore.properties"
    )
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.struk.seeker"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.struk.seeker"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = file(keystoreProps.getProperty("storePasswordFile")).readText().trim()
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        // LOCAL ONLY, never for the store: the release build's optimisation (R8, not debuggable)
        // signed with the debug key and carrying the debug fixture hooks, so motion can be judged
        // on the phone at release speed. `gradle assemblePerf`.
        create("perf") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    sourceSets {
        getByName("perf") {
            kotlin.srcDir("src/debug/java")
            assets.srcDir("src/debug/assets")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
