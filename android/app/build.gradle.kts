import java.util.Properties

plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.2.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21"
    id("com.chaquo.python") version "17.2.0"
}

val abisMediaFlow = setOf("arm64-v8a", "x86_64")

// Assinatura de distribuição: caminho para um arquivo .properties fora do
// repositório com storeFile, storePassword, keyAlias e keyPassword.
// Sem a variável, o build release sai sem assinatura.
val assinatura = providers.environmentVariable("MEDIAFLOW_ASSINATURA").orNull?.let { caminho ->
    Properties().apply { file(caminho).inputStream().use(::load) }
}
val pastaMotor = providers.environmentVariable("MEDIAFLOW_ANDROID_MOTOR")
    .map { file(it) }.orElse(rootProject.layout.buildDirectory.dir("motor/nativos").map { it.asFile })

val documentos = tasks.register<Sync>("prepararDocumentosOficiais") {
    from(rootProject.layout.projectDirectory.dir("../desktop/src/mediaflow/documentos")) {
        include("termos.json", "links-oficiais.json", "MediaFlow-MIT.txt")
        into("documentos")
    }
    into(layout.buildDirectory.dir("documentos-oficiais"))
}

android {
    namespace = "com.mediaflow.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mediaflow.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 25
        versionName = "1.3.0"
        ndk { abiFilters += abisMediaFlow }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (assinatura != null) {
            create("distribuicao") {
                storeFile = file(assinatura.getProperty("storeFile"))
                storePassword = assinatura.getProperty("storePassword")
                keyAlias = assinatura.getProperty("keyAlias")
                keyPassword = assinatura.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Tira o que não é usado e otimiza o resto; o que o Python chama por reflexão está nas regras.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "regras-r8.pro")
            signingConfig = signingConfigs.findByName("distribuicao")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets["main"].assets.srcDir(documentos)
    sourceSets["main"].jniLibs.srcDir(pastaMotor)
    sourceSets["main"].assets.srcDir(pastaMotor.map { it.parentFile.resolve("licencas") })
    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/libmf_*.so"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

val conferirMotor by tasks.registering {
    doLast {
        val pasta = pastaMotor.get()
        val ausentes = abisMediaFlow.flatMap { abi ->
            listOf("libmf_ffmpeg.so", "libmf_qjs.so").map { File(pasta, "$abi/$it") }
        }.plus(listOf("FFmpeg-LGPL-2.1", "LAME-LGPL", "QuickJS-NG-MIT").map {
            pasta.parentFile.resolve("licencas/$it")
        }).filterNot { it.isFile && it.length() > 0 }
        check(ausentes.isEmpty()) {
            "Compile o motor nativo com packaging/android/compilar-midias.sh. Faltam: ${ausentes.joinToString()}"
        }
    }
}
tasks.named("preBuild") { dependsOn(conferirMotor, documentos) }

chaquopy {
    defaultConfig {
        version = "3.15"
        providers.environmentVariable("MEDIAFLOW_BUILD_PYTHON").orNull?.let { buildPython(it) }
        pip {
            options("--only-binary=:all:")
            install("yt-dlp==2026.12.12")
            install("yt-dlp-ejs==0.8.0")
        }
        extractPackages("yt_dlp_ejs")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.activity:activity-compose:1.12.4")
    // Tela de abertura do sistema (Android 12+) com o mesmo visual no Android 8 a 11.
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("io.coil-kt.coil3:coil-compose:3.4.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.4.0")
    // Mesma versão que o Coil já traz; usada direto nos links HTTPS (Rede.kt).
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Player de áudio local com sessão de mídia do Android. Só o ExoPlayer e a
    // sessão: sem módulos de streaming (HLS, DASH), interface de vídeo ou DRM.
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-session:1.11.2")
    // CVE-2026-102554: substitui a versão transitiva do Media3.
    implementation("com.google.guava:guava:33.7.2-android")

    testImplementation("junit:junit:4.13.2")
    // O org.json do android.jar não tem implementação nos testes locais.
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
