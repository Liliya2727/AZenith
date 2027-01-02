@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.agp.app)
}

android {
    namespace = "zx.azenith.gesturehook"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "zx.azenith.gesturehook"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            val ksFile = file("../app/azenith.jks")
            val pwd = System.getenv("KS_PWD")
            val alias = System.getenv("KS_ALIAS")
            if (ksFile.exists() && ksFile.length() > 0 &&
                !pwd.isNullOrEmpty() && !alias.isNullOrEmpty()
            ) {
                storeFile = ksFile
                storePassword = pwd
                keyAlias = alias
                keyPassword = pwd
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            vcsInfo.include = false
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:101.0.1")
}
