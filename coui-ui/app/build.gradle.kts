plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.mangi.balbar"
    compileSdk = 37
    compileSdkMinor = 2
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "io.github.mangi.balbar"
        minSdk = 34
        targetSdk = 36
        versionCode = 12
        versionName = "1.4.2"
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        create("release") {
            storeFile = file("../../keystore.jks")
            storePassword = "gw123456"
            keyAlias = "gw"
            keyPassword = "gw123456"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            excludes += "META-INF/*.version"
        }
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("io.github.itoseo:coui:0.0.1-alpha12")
    implementation("io.github.itoseo:coui-icons:0.0.1-alpha12")
    compileOnly(files("libs/xposed-stub.jar"))
}
