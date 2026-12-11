plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Versión visible (la misma de softmasters.project.json). El código son los minutos desde 1970:
// siempre sube, así Android acepta instalar encima de la versión anterior (web o nativa).
val zVersion = "1.6.1"
val zCode = (System.currentTimeMillis() / 60000L).toInt()

android {
    namespace = "com.softmasterscol.zintonia"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.softmasterscol.zintonia"
        minSdk = 24
        targetSdk = 35
        versionCode = zCode
        versionName = zVersion
        // Solo procesadores ARM (TV box, Fire TV, Onn): así el APK no carga librerías que no se usan.
        if (!project.hasProperty("todasAbi")) ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    // Siempre la misma llave (android-tv/firma/debug.keystore): los equipos actualizan sin desinstalar.
    signingConfigs {
        create("zintonia") {
            storeFile = file("../../android-tv/firma/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("zintonia")
        }
        debug {
            signingConfig = signingConfigs.getByName("zintonia")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Capturas de pantalla de prueba (solo si se piden): ./gradlew testDebugUnitTest -Pcapturas
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    if (!project.hasProperty("capturas")) exclude("**/ScreenshotsTest*")
    systemProperty("zshots", if (project.hasProperty("capturas")) "1" else "0")
    systemProperty("zshotsDir", rootProject.file("capturas").absolutePath)
}

dependencies {
    val media3 = "1.8.0"
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Decodificadores FFmpeg (MPEG-2, MP2, AC-3...) para canales que el equipo no sabe abrir. Licencia GPL-3.
    implementation("io.github.anilbeesetti:nextlib-media3ext:$media3-0.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Robolectric: versión del motor gráfico que se usa para las capturas de pantalla.
configurations.configureEach {
    resolutionStrategy.force("org.robolectric:nativeruntime-dist-compat:1.0.17")
}
