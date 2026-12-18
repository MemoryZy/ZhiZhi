import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 签名材料不入库：优先取 local.properties，其次取环境变量，都缺就出未签名包
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(key: String, env: String): String? =
    (localProps.getProperty(key) ?: System.getenv(env))?.trim()?.takeIf { it.isNotEmpty() }

val storePath = signingValue("signing.storeFile", "ZHIZHI_STORE_FILE")
val hasSigning = storePath != null && rootProject.file(storePath).exists()

android {
    namespace = "cn.memoryzy.zhizhi"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "cn.memoryzy.zhizhi"
        minSdk = 26
        targetSdk = 37
        versionCode = 180
        versionName = "1.1.38"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (hasSigning) {
                storeFile = rootProject.file(storePath!!)
                storePassword = signingValue("signing.storePassword", "ZHIZHI_STORE_PASSWORD")
                keyAlias = signingValue("signing.keyAlias", "ZHIZHI_KEY_ALIAS")
                keyPassword = signingValue("signing.keyPassword", "ZHIZHI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
                keepRules {
                    includeDefault = true
                    files.add(file("proguard-rules.pro"))
                }
            }
            isShrinkResources = true
            signingConfig = if (hasSigning) signingConfigs.getByName("release") else null
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/*.kotlin_module"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/versions/**"
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}






















