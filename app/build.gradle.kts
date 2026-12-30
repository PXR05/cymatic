import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val keystoreProps =
    Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) file.inputStream().use(::load)
    }
android {
    namespace = "com.pxr.cymatic"
    ndkVersion = "29.0.14206865"
    flavorDimensions += "distribution"
    defaultConfig {
        applicationId = "com.pxr.cymatic"
    }
    productFlavors {
        create("github") {
            dimension = "distribution"
        }
        create("play") {
            dimension = "distribution"
        }
    }
    signingConfigs {
        create("release") {
            val storeFilePath =
                System.getenv("SIGNING_STORE_FILE")
                    ?: providers.gradleProperty("SIGNING_STORE_FILE").orNull
                    ?: keystoreProps.getProperty("ANDROID_KEYSTORE_PATH")
            val storePass =
                System.getenv("SIGNING_STORE_PASSWORD")
                    ?: providers.gradleProperty("SIGNING_STORE_PASSWORD").orNull
                    ?: keystoreProps.getProperty("ANDROID_KEYSTORE_PASSWORD")
            val alias =
                System.getenv("SIGNING_KEY_ALIAS")
                    ?: providers.gradleProperty("SIGNING_KEY_ALIAS").orNull
                    ?: keystoreProps.getProperty("ANDROID_KEY_ALIAS")
            val keyPass =
                System.getenv("SIGNING_KEY_PASSWORD")
                    ?: providers.gradleProperty("SIGNING_KEY_PASSWORD").orNull
                    ?: keystoreProps.getProperty("ANDROID_KEY_PASSWORD")
            if (!storeFilePath.isNullOrBlank()) {
                val candidate = file(storeFilePath)
                if (candidate.exists()) {
                    storeFile = candidate
                    storePassword = storePass
                    keyAlias = alias
                    keyPassword = keyPass
                }
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-dev"
        }
        release {
            val releaseSigning = signingConfigs.getByName("release")
            if (releaseSigning.storeFile != null) {
                signingConfig = releaseSigning
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}
dependencies {
    implementation(project(":shared:music"))
    implementation(project(":shared:peq"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.guava)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.orgjson)
}
