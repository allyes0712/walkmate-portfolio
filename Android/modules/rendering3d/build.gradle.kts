plugins {
    id("com.android.library")
}

android {
    namespace = "com.example.chatagent.platform.rendering3d"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(libs.filament.utils)
    api(libs.filament.gltfio)
}
