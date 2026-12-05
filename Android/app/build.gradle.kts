import java.util.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        FileInputStream(localPropertiesFile).use { load(it) }
    }
}
val kmaAuthKey: String = localProperties.getProperty("kma.authKey") ?: System.getenv("KMA_AUTH_KEY").orEmpty()
val mapsApiKey: String = localProperties.getProperty("maps.apiKey") ?: System.getenv("MAPS_API_KEY").orEmpty()
val kakaoNativeAppKey: String = localProperties.getProperty("kakao.nativeAppKey")
    ?: System.getenv("KAKAO_NATIVE_APP_KEY").orEmpty()
val walkSharingBaseUrl = localProperties.getProperty("walkSharing.baseUrl")
    ?: System.getenv("WALK_SHARING_BASE_URL").orEmpty()
val isolatedRefactorTests = providers.gradleProperty("isolatedRefactorTests")
    .map(String::toBoolean)
    .orElse(false)

fun String.asBuildConfigString(): String =
    "\"${replace("\\", "\\\\").replace("\"", "\\\"")}\""

val promptResources = layout.buildDirectory.dir("generated/promptResources")
val syncPromptResources by tasks.registering(Sync::class) {
    from("src/main/java/com/example/chatagent/feature/chat/prompt/templates") {
        include("**/*.md")
        into("prompt/templates")
    }
    from("src/main/java/com/example/chatagent/feature/memory/prompt/templates") {
        include("**/*.md")
        into("prompt/templates")
    }
    into(promptResources)
}

android {
    namespace = "com.walkmate"
    compileSdk = 37

    defaultConfig {
        applicationId = providers.gradleProperty("applicationIdOverride").orNull ?: "com.walkmate"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        // APK에는 앱에서 실제로 읽는 서비스 설정만 포함한다.
        buildConfigField("String", "KMA_AUTH_KEY", kmaAuthKey.asBuildConfigString())
        buildConfigField("String", "KAKAO_NATIVE_APP_KEY", kakaoNativeAppKey.asBuildConfigString())
        buildConfigField("String", "WALK_SHARING_BASE_URL", walkSharingBaseUrl.asBuildConfigString())
        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey
        javaCompileOptions.annotationProcessorOptions.arguments["room.schemaLocation"] = file("src/androidTest/assets").path

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Kakao Maps SDK v2 ships native binaries for ARM devices only.
            abiFilters.add("arm64-v8a")
        }
    }

    buildTypes {
        debug {
            // Run on the native emulator ABI as well as physical ARM64 devices.
            ndk.abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
            // adb reverse lets two debug devices use the same development server over USB.
            buildConfigField("String", "WALK_SHARING_BASE_URL",
                walkSharingBaseUrl.ifBlank { "http://127.0.0.1:8787" }.asBuildConfigString())
            // Opt-in verification build never replaces the user's installed app/data.
            if (isolatedRefactorTests.get()) {
                applicationIdSuffix = ".refactor"
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Keep editable prompt documents with their feature; package them as JVM resources.
    sourceSets["main"].resources.srcDir(promptResources.get().asFile)
}

tasks.named("preBuild").configure { dependsOn(syncPromptResources) }
tasks.matching { it.name.endsWith("JavaRes") || it.name.endsWith("JavaResource") }
    .configureEach { dependsOn(syncPromptResources) }

tasks.configureEach {
    if (name.startsWith("connected") && name.endsWith("AndroidTest")) {
        doFirst {
            check(isolatedRefactorTests.get()) {
                "기기 계측 테스트에는 사용자 앱 데이터를 보호하는 " +
                    "-PisolatedRefactorTests=true 옵션이 필요합니다."
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

tasks.withType<Test>().configureEach {
    classpath = project.files(
        classpath.filter { it.name.startsWith("json-") },
        classpath.filter { !it.name.startsWith("json-") }
    )
}

configurations.all {
    exclude(group = "com.intellij", module = "annotations")
}

dependencies {
    implementation(project(":colorfind"))
    implementation(project(":ai-engine"))
    implementation(project(":music"))
    implementation(project(":rendering3d"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.work.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.material.icons)

    // Local AI runtime is provided by :ai-engine.
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.okhttp)
    annotationProcessor(libs.androidx.room.compiler)

    // Filament 3D
    implementation(libs.filament.utils)
    implementation(libs.filament.gltfio)

    // Google Maps & Location
    implementation(libs.maps.compose)
    implementation(libs.play.services.maps)
    implementation(libs.play.services.location)

    // TEST: MapLibre History territory rendering prototype
    implementation(libs.maplibre)

    // Kakao Maps: POI-rich live walking map. History remains on MapLibre.
    implementation(libs.kakao.maps)

    // Palette & Image Loading
    implementation(libs.palette)
    implementation(libs.coil)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("local.llamacpp:llamacpp-fixed:1.0@aar")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
