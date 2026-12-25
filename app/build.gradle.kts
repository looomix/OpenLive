plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// 正式发布签名：密钥库与口令只通过环境变量注入（本地发布脚本或 GitHub Actions Secrets），绝不提交到仓库。
// 未提供签名环境变量时（普通开发 / 调试构建），release 变体保持未签名，不影响 debug 构建与单测。
val releaseKeystoreFile: java.io.File? = providers.environmentVariable("OPENLIVE_KEYSTORE_FILE").orNull
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }
val releaseKeystorePassword: String? = providers.environmentVariable("OPENLIVE_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias: String? = providers.environmentVariable("OPENLIVE_KEY_ALIAS").orNull
val releaseKeyPassword: String? = providers.environmentVariable("OPENLIVE_KEY_PASSWORD").orNull
val hasReleaseSigning: Boolean = releaseKeystoreFile?.isFile == true &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "io.github.looomix.openlive"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.looomix.openlive"
        // Android 5.0+：覆盖尽可能多的安卓手机；不按 ABI 拆包（应用无原生 .so，单 APK 通用）
        minSdk = 21
        targetSdk = 35
        versionCode = 7
        versionName = "0.6.0"
    }

    // 一套代码，两个形态：手机端（LAUNCHER 入口）与 TV 端（LEANBACK_LAUNCHER 入口 + 横幅）
    flavorDimensions += "form"
    productFlavors {
        create("mobile") {
            dimension = "form"
            // 手机端：io.github.looomix.openlive
        }
        create("tv") {
            dimension = "form"
            // 独立包名，可与手机端同时安装在同一台设备
            applicationIdSuffix = ".tv"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                // Android 5.0（minSdk 21）需要 v1 签名兼容；v2 提供更快更完整的校验
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            // R8 缩减代码与资源；Media3 / Room 自带 consumer rules，额外规则见 proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":feature:live"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
}