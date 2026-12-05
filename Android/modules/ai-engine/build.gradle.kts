plugins {
    id("com.android.library")
    id("maven-publish")
}

group = "com.example.chatagent"
version = "1.0.0"

android {
    namespace = "com.example.chatagent.platform.ai"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    publishing {
        singleVariant("release")
    }
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                artifactId = "ai-engine"
                from(components["release"])
            }
            create<MavenPublication>("llamacppRuntime") {
                groupId = "local.llamacpp"
                artifactId = "llamacpp-fixed"
                version = "1.0"
                artifact(layout.projectDirectory.file("libs/llamacpp-fixed.aar")) {
                    extension = "aar"
                }
            }
        }
        repositories {
            maven {
                name = "distributionBundle"
                url = uri(layout.buildDirectory.dir("maven-repository").get().asFile)
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    api(libs.coroutines.core)
    // Published through the settings-level flat directory so the AAR is transitive to host apps.
    implementation("local.llamacpp:llamacpp-fixed:1.0@aar")
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
}

tasks.withType<Test>().configureEach {
    classpath = project.files(
        classpath.filter { it.name.startsWith("json-") },
        classpath.filter { !it.name.startsWith("json-") }
    )
}
