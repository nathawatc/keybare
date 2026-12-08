import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.nathawatc.keybare"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.nathawatc.keybare"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // AGP 9 marks localeFilters @Incubating; it replaces deprecated resourceConfigurations.
    @Suppress("UnstableApiUsage")
    androidResources {
        localeFilters += listOf("en", "th")
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            // AGP 9 marks vcsInfo @Incubating with no stable alternative to omit VCS metadata.
            @Suppress("UnstableApiUsage")
            vcsInfo {
                include = false
            }
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        resources {
            excludes += listOf(
                "kotlin/*.kotlin_builtins",
                "kotlin/**/*.kotlin_builtins",
                "META-INF/*.kotlin_module",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestRuntimeOnly(libs.androidx.test.runner)
}
