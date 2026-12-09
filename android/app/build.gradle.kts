plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.gramsetu.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gramsetu.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        resourceConfigurations += listOf("en", "hi")
        buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8000/\"")
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:ai"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:hub"))
    implementation(project(":feature:grievance"))
    implementation(project(":feature:assistant"))
    implementation(project(":feature:field"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
}

tasks.register("checkDebugApkSize") {
    group = "verification"
    description = "Verify every per-ABI debug APK stays strictly below the 30 MB MVP base APK budget."
    dependsOn("assembleDebug")
    doLast {
        val apkDir = layout.buildDirectory.dir("outputs/apk/debug").get().asFile
        val apkFiles =
            apkDir.walkTopDown().filter { it.isFile && it.extension == "apk" }.toList()
        require(apkFiles.isNotEmpty()) { "No debug APKs found under ${apkDir.absolutePath}" }
        val maxBytes = 30L * 1024L * 1024L
        apkFiles.forEach { apkFile ->
            val sizeMb = apkFile.length().toDouble() / (1024.0 * 1024.0)
            logger.lifecycle("Debug APK ${apkFile.name}: ${"%.2f".format(sizeMb)} MB (budget < 30.00 MB)")
            require(apkFile.length() < maxBytes) {
                "Debug APK ${apkFile.name} exceeded 30 MB budget: ${"%.2f".format(sizeMb)} MB"
            }
        }
    }
}
