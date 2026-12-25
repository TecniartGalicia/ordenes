import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.argalla.ordenes"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.argalla.ordenes"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    // La clave de publicación vive fuera del repositorio; sin ella, la versión de publicación no se firma
    val firma = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (firma != null) create("publicacion") {
            storeFile = file(firma.getProperty("storeFile"))
            storePassword = firma.getProperty("storePassword")
            keyAlias = firma.getProperty("keyAlias")
            keyPassword = firma.getProperty("keyPassword")
        }
    }
    buildTypes {
        // los filtros de ABI se suman entre bloques: por eso van en cada tipo y no en defaultConfig
        debug { ndk { abiFilters += listOf("arm64-v8a", "x86_64") } }
        // La de pruebas con la firma de publicación: se instala encima de la publicada (y al revés) sin perder lo aprendido ni el agente
        create("pruebas") {
            initWith(getByName("debug"))
            matchingFallbacks += "debug"
            if (firma != null) signingConfig = signingConfigs.getByName("publicacion")
        }
        release {
            // los teléfonos de verdad: x86_64 solo sirve para el emulador
            ndk { abiFilters += listOf("arm64-v8a") }
            isMinifyEnabled = false
            if (firma != null) signingConfig = signingConfigs.getByName("publicacion")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += "litertlm" }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.litertlm)
    // Huella de voz: sherpa-onnx 2.0.4 con onnxruntime dentro (Apache 2.0). Se baja con herramientas/descargas.sh
    implementation(files("libs/sherpa-onnx-static-2.0.4.aar"))
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // org.json de verdad en las pruebas (el de android.jar son solo firmas): el Reflejo lee su vocabulario en JSON
    testImplementation("org.json:json:20240303")
}
