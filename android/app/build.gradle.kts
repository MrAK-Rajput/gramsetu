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
        debug {
            val debugApiUrl =
                (project.findProperty("GRAMSETU_DEBUG_API_BASE_URL") as? String)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "http://10.0.2.2:8000/"
            buildConfigField("String", "API_BASE_URL", "\"$debugApiUrl\"")
        }
        release {
            val releaseApiUrl =
                (project.findProperty("GRAMSETU_API_BASE_URL") as? String)
                    ?.trim()
                    ?: "https://api.gramsetu.example.invalid/"
            require(releaseApiUrl.startsWith("https://")) {
                "Release API_BASE_URL must use https://"
            }
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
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

fun verifyApkDirBudget(
    apkDir: File,
    variantLabel: String,
    logger: org.gradle.api.logging.Logger,
) {
    val apkFiles = apkDir.walkTopDown().filter { it.isFile && it.extension == "apk" }.toList()
    require(apkFiles.isNotEmpty()) { "No $variantLabel APKs found under ${apkDir.absolutePath}" }
    val maxBytes = 30L * 1024L * 1024L
    apkFiles.forEach { apkFile ->
        val sizeMb = apkFile.length().toDouble() / (1024.0 * 1024.0)
        logger.lifecycle("$variantLabel APK ${apkFile.name}: ${"%.2f".format(sizeMb)} MB (budget < 30.00 MB)")
        require(apkFile.length() < maxBytes) {
            "$variantLabel APK ${apkFile.name} exceeded 30 MB budget: ${"%.2f".format(sizeMb)} MB"
        }
    }
}

tasks.register("checkDebugApkSize") {
    group = "verification"
    description = "Verify every per-ABI debug APK stays strictly below the 30 MB MVP base APK budget."
    dependsOn("assembleDebug")
    doLast {
        verifyApkDirBudget(layout.buildDirectory.dir("outputs/apk/debug").get().asFile, "Debug", logger)
    }
}

tasks.register("checkReleaseApkSize") {
    group = "verification"
    description = "Verify every per-ABI R8-minified release APK stays strictly below the 30 MB MVP base APK budget."
    dependsOn("assembleRelease")
    doLast {
        verifyApkDirBudget(layout.buildDirectory.dir("outputs/apk/release").get().asFile, "Release", logger)
    }
}
