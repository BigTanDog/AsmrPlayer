import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

/**
 * release 签名从 `local.properties` 读（该文件不入库，见 `decisions/010`）。
 * 四项缺一就退回 debug 签名并打警告——宁可出一个能装的包，也不要让 `assembleRelease` 卡在找 keystore。
 */
val signingProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val storePath: String? = signingProps.getProperty("asmr.storeFile")
val storePasswordValue: String? = signingProps.getProperty("asmr.storePassword")
val keyAliasValue: String? = signingProps.getProperty("asmr.keyAlias")
val keyPasswordValue: String? = signingProps.getProperty("asmr.keyPassword")
val hasReleaseSigning = listOf(storePath, storePasswordValue, keyAliasValue, keyPasswordValue)
    .all { !it.isNullOrBlank() } && storePath != null && file(storePath).exists()

if (!hasReleaseSigning) {
    logger.warn("[asmr] 未配置 release 签名（local.properties 的 asmr.* 四项），本次 release 包将用 debug 签名")
}

android {
    namespace = "com.localmusic.asmr"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.localmusic.asmr"
        minSdk = 26
        targetSdk = 35
        // 发布线见总计划 §7：M0 0.1.0 / MVP-0 0.2.0 / S3 0.3.0 / S4 0.4.0 / S5 开发期 0.5.0
        // / S8 账号 0.6.0 / S7 下载与图片查看 0.7.0 / R12 关于页 0.7.1 / R13 定时倒计时 0.7.2
        // / R14 本地页目录切换 0.7.3 / R15 收尾审计 0.7.4 / MVP-1 1.0.0（versionCode 12）
        // / R17 播放条↔播放页联动动画 1.0.1（versionCode 13）
        // / R18 搜索框焦点取消 + 播放页收起卡死 1.0.2（versionCode 14）
        // / R19 无SE 标记与隐藏 + 定时淡出改 5 秒 1.0.3（versionCode 15）
        // / R20 播放页标题跳详情 + 在线搜索模式 1.0.4（versionCode 16）
        // / R21 在线加官方「热门 / 推荐」两档 1.0.5（versionCode 17）
        // / R22 在线换列表（排序 / 中文 / 搜索 / 刷新）回到顶部 1.0.6（versionCode 18）
        // / R23 默认线路空白 + 首次有效线路绑定默认 + 恢复默认线路 1.0.7（versionCode 19）
        // / R24 详情页收藏（加入/移出播放列表，爱心 + 弹窗）1.0.8（versionCode 20）
        // / R25 详情页相似作品（chips 末位标签 + 页内作品列表）1.0.9（versionCode 21）
        // 规则（用户 2026-11-07 定）：每做一处小改动，末位 +1；versionCode 必须同步 +1（否则装不上）
        versionCode = 21
        versionName = "1.0.9"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(storePath!!)
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    buildTypes {
        debug {
            // debug 与 release 签名不同，同包名只能覆盖安装（INSTALL_FAILED_UPDATE_INCOMPATIBLE），
            // 而卸载 release 会清掉 SAF 授权与播放进度。加后缀让两个包能并存，
            // 也就不用为了验 debug 把用户的进度删掉（workbuddy 审阅：这是自己给自己挖的坑）
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // 验证用独立包名：`-PasmrTestSuffix` 出的包叫 com.localmusic.asmr.rel，
            // 可以和手机上已装的 debug 包并存，避免为了验 R8 覆盖安装而清掉用户的播放进度。
            // 正式产物不带这个参数，包名仍是 com.localmusic.asmr。
            if (project.hasProperty("asmrTestSuffix")) {
                applicationIdSuffix = ".rel"
                versionNameSuffix = "-reltest"
            }
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // 兜底：能装、能测，但签名与 debug 相同，不能当正式产物分发
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)

    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.coil.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
