import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.xianji.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.xianji.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "1.4.2"
        // 「意见反馈」的收件邮箱；隐私政策「联系我们」里也写了这个地址，改的话两份 strings.xml 一起改
        buildConfigField("String", "FEEDBACK_EMAIL", "\"2621393277@proton.me\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 这里不签名，打包后由下面的 signReleaseApk 用正式密钥加签名轮换签名
            signingConfig = null
            // 手机都是 ARM 芯片；x86 只有模拟器用，去掉能省 20MB 左右。
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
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

/*
 * 正式签名。密钥不进仓库：在 local.properties 里写 xianji.signing.dir=密钥目录（这台电脑是 F:\claude_env\keys），
 * 目录里要有 xianji-release.jks（正式密钥）、xianji-release.pass（它的口令）、
 * xianji-legacy-debug.keystore（1.2.0 及以前签名用的调试密钥）和 xianji-lineage.bin（新旧密钥的轮换证明）。
 *
 * 1.2.0 及以前是用调试证书签名发出去的。这里用签名轮换（APK 签名方案 v3）证明新旧密钥属于同一个开发者：
 * Android 9 起按新密钥认 App，Android 8 仍按旧证书（v2 签名还是旧密钥），老用户都能直接覆盖升级、数据保留。
 * 这些密钥文件一旦丢失，以后发的新版本就没法覆盖安装了，务必另外备份。
 */
val signingDir: File? = rootProject.file("local.properties").takeIf { it.isFile }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } }.getProperty("xianji.signing.dir") }
    ?.let(::File)

val signReleaseApk by tasks.registering(Exec::class) {
    description = "用正式密钥加签名轮换给 release 安装包签名，输出 xianji-<版本>.apk"
    val apkDir = layout.buildDirectory.dir("outputs/apk/release")
    val unsigned = apkDir.map { it.file("app-release-unsigned.apk") }
    val signed = apkDir.map { it.file("xianji-${android.defaultConfig.versionName}.apk") }
    inputs.file(unsigned)
    outputs.file(signed)
    val tool = if (System.getProperty("os.name").startsWith("Windows")) "apksigner.bat" else "apksigner"
    executable = android.sdkDirectory.resolve("build-tools/${android.buildToolsVersion}/$tool").path
    doFirst {
        val dir = signingDir ?: throw GradleException("没有正式签名密钥：在 local.properties 里设置 xianji.signing.dir")
        args(
            "sign",
            "--ks", dir.resolve("xianji-legacy-debug.keystore").path, "--ks-key-alias", "androiddebugkey", "--ks-pass", "pass:android",
            "--next-signer",
            "--ks", dir.resolve("xianji-release.jks").path, "--ks-key-alias", "xianji", "--ks-pass", "file:" + dir.resolve("xianji-release.pass").path,
            "--lineage", dir.resolve("xianji-lineage.bin").path,
            "--rotation-min-sdk-version", "28",
            "--out", signed.get().asFile.path,
            unsigned.get().asFile.path,
        )
    }
}

afterEvaluate {
    tasks.named("assembleRelease") { finalizedBy(signReleaseApk) }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.text.chinese)
    implementation(libs.zxing.core)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.sqlite.jdbc)
}
