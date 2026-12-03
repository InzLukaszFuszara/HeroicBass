plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "pl.heroicbass.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.heroicbass.launcher"
        minSdk = 28
        // targetSdk 28 celowo: od targetSdk 29 Android blokuje execve() plików
        // z katalogu danych aplikacji (W^X), a Wine i glibc z imagefs muszą się
        // stamtąd uruchamiać. Tak samo robi Winlator. Jako aplikacja systemowa
        // wbudowana w obraz Bass OS można to później zmienić (patrz bass-os/).
        @Suppress("ExpiredTargetSdkVersion")
        targetSdk = 28
        versionCode = 7
        versionName = "0.7.0"

        ndk { abiFilters += listOf("x86_64") }
    }

    // Stały klucz wydań z zmiennych środowiskowych (w GitHub Actions – z sekretów repozytorium).
    // Bez niego build podpisuje się kluczem debug: APK działa, ale kolejne wersje
    // z innych maszyn nie zainstalują się jako aktualizacja. Instrukcja: docs/RELEASES.md.
    val releaseKeystore = System.getenv("HEROICBASS_KEYSTORE")?.let { file(it) }?.takeIf { it.isFile }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("HEROICBASS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HEROICBASS_KEY_ALIAS")
                keyPassword = System.getenv("HEROICBASS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    packaging {
        resources.excludes += setOf("META-INF/*")
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")

    testImplementation("junit:junit:4.13.2")
    testImplementation("io.cucumber:cucumber-java:7.20.1")
    testImplementation("io.cucumber:cucumber-junit:7.20.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
