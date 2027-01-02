plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Keystore de firma de releases. Lo genera el workflow de GitHub Actions la
// primera vez y lo commitea al repo: así TODOS los releases salen firmados
// con la MISMA clave y se instalan encima del anterior sin desinstalar.
// Si no existe (build local sin keystore), se firma con la clave debug.
val keystoreFile = rootProject.file("keystore/multiperfil.jks")

android {
    namespace = "com.wrs.multiperfil"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.wrs.multiperfil"
        minSdk = 28
        targetSdk = 34
        versionCode = 23
        versionName = "2.11"
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("releaseStore") {
                storeFile = keystoreFile
                storePassword = System.getenv("MP_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
                    ?: "multiperfil2024"
                keyAlias = "multiperfil"
                keyPassword = System.getenv("MP_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
                    ?: "multiperfil2024"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystoreFile.exists()) {
                signingConfigs.getByName("releaseStore")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    // onBackPressedDispatcher.addCallback y registerForActivityResult
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.google.code.gson:gson:2.11.0")
}
