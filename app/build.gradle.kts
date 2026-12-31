import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// 簽署資訊放在不進版控的 keystore.properties（見 docs/上架/簽署說明.md）。當成 UTF-8 文字讀：Windows 帳號是中文名字時，路徑裡會有中文
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply { if (keystoreFile.exists()) load(keystoreFile.readText().removePrefix("\uFEFF").reader()) }

// 正式的朋友伺服器（Firebase）：主控台下載的 google-services.json 放在 app/，不進版控（見 docs/設計/Firebase做法.md）。
// 只拿資料庫網址和網頁金鑰。沒有這個檔案也能建置，朋友功能會寫「還沒開通」。
// 跑手機端測試時當作沒有這個檔案：測試只連電腦上的測試伺服器，不會在真的資料庫留下東西。
fun Any?.at(key: String): Any? = (this as? Map<*, *>)?.get(key)
val testing = gradle.startParameter.taskNames.any { "AndroidTest" in it } && !project.hasProperty("ontimeReal")
val firebase = providers.fileContents(layout.projectDirectory.file("google-services.json")).asText.orNull?.takeUnless { testing }?.let { JsonSlurper().parseText(it) }
// 先下載檔案、後建資料庫的話，檔案裡沒有網址：用新加坡預設的那一個
val firebaseUrl = firebase.at("project_info").let { p -> p.at("firebase_url") ?: p.at("project_id")?.let { "https://$it-default-rtdb.asia-southeast1.firebasedatabase.app" } }
val firebaseKey = ((firebase.at("client") as? List<*>)?.firstOrNull().at("api_key") as? List<*>)?.firstOrNull().at("current_key")

android {
    namespace = "com.example.myapplicationproject"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.myapplicationproject"
        minSdk = 24
        targetSdk = 37
        versionCode = 5
        versionName = "1.4"
        // App 內建的朋友伺服器：有 google-services.json 就用 Firebase；-PontimeRelayUrl=https://… 可以換成測試用的。都沒有就是空字串（尚未開通）
        val relay = project.findProperty("ontimeRelayUrl") ?: firebaseUrl?.let { "firebase+$it" } ?: ""
        buildConfigField("String", "RELAY_URL", "\"$relay\"")
        buildConfigField("String", "CLOUD_KEY", "\"${firebaseKey ?: ""}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreFile.exists()) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
    }
    lint {
        // androidx.fragment 內附的這三項檢查會順著呼叫關係一路往下找，畫面裡巢狀函式一多就算不完
        // （2026-12-29 實測跑 50 分鐘沒結束，執行緒停在 UnsafeFragmentLifecycleObserverDetector）。
        // 它們查的是「Fragment 裡要用 viewLifecycleOwner 註冊觀察者」，已人工逐一確認，見 docs/測試/測試紀錄.md 的 K-002。
        disable += setOf("FragmentLiveDataObserve", "FragmentBackPressedCallback", "FragmentAddMenuProvider")
    }
}

// Google Play 不接受 com.example；正式版用自己的 ID，測試版維持原 ID 以保留既有資料。
androidComponents {
    onVariants(selector().withBuildType("release")) { it.applicationId.set("tw.ontimeteam.ontime") }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    
    // UI & Navigation
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    
    // Lifecycle & Coroutines
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.kotlinx.coroutines.android)
    
    // Location, Maps & Places
    implementation(libs.play.services.location)
    implementation(libs.osmdroid.android)
    
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}