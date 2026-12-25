plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val ksPath = System.getenv("KS_FILE") ?: ""
val hasKs = ksPath.isNotEmpty() && file(ksPath).exists()

android {
    namespace = "com.exory.keyvault"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.exory.keyvault"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("VERSION_CODE") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = (project.findProperty("appVersion") as String?) ?: "1.0.0-beta.1"
    }
    signingConfigs {
        if (hasKs) {
            create("fixed") {
                storeFile = file(ksPath)
                storeType = "pkcs12"
                storePassword = System.getenv("KS_PASSWORD")
                keyAlias = System.getenv("KS_ALIAS")
                keyPassword = System.getenv("KS_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = !project.hasProperty("noMinify")
            isShrinkResources = !project.hasProperty("noMinify")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasKs) signingConfigs.getByName("fixed") else signingConfigs.getByName("debug")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests.all { it.useJUnitPlatform() } }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("com.lambdapioneer.argon2kt:argon2kt:1.6.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment:1.6.2")
    implementation("androidx.autofill:autofill:1.1.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.3")
    testImplementation("com.code-intelligence:jazzer-junit:0.24.0")
    testImplementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
}
