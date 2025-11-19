plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
}

android {
    namespace = "com.jjworkshop.android.radiosnap"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jjworkshop.android.radiosnap.free"
        minSdk = 30
        targetSdk = 35
        versionCode = 23
        versionName = "3.1.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true    // 日本語のみなのでワーニング回避
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE" // または 'FULL'
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }

    // デバッグモード設定
    buildTypes {
        buildTypes {
            release {
                isDebuggable = false
            }
            debug {
                isDebuggable = true
            }
        }
    }

    // BuildConfig を使えるように
    buildFeatures {
        buildConfig = true
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.play.services.maps)

    // GPS関連
    implementation(libs.play.services.location)

    // material-dialogs（マテリアルダイアログ）
    implementation(libs.core)

    // Picasso（画像キャッシュライブラリ）
    implementation(libs.picasso)

    // Rx 関連
    implementation(libs.rxandroid)
    implementation(libs.rxjava)
    implementation(libs.rxbinding)
    implementation(libs.rxbinding.appcompat.v7)

    // バックグラウンドタスク用
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.concurrent.futures.ktx)
    implementation(libs.guava)

    // HTTPリクエスト（radikoの認証で利用）
    implementation(libs.okhttp)

    // ULID（26バイトの一意な文字列を生成）
    implementation(libs.de.huxhorn.sulky.ulid)

    // Fuel（API通信用ライブラリ for kotlin）
    implementation(libs.fuel)
    implementation(libs.fuel.android)
    implementation(libs.fuel.json)

    // radikoの番組Downloadで利用
    implementation(libs.okhttp)
    implementation(libs.ffmpeg.kit.full)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.recyclerview)

    // メディアライブラリ
    implementation (libs.androidx.media)
    implementation(libs.androidx.work.runtime.ktx)
    implementation (libs.androidx.media3.exoplayer)
    implementation (libs.androidx.media3.ui)

    // Gson（JSON変換ライブラリ）
    implementation(libs.gson)
}