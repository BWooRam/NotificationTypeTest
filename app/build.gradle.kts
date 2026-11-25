plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("com.google.gms.google-services")
}

android {
    namespace = "com.hyundaiht.fcmtest"
    compileSdk = 37

    // FCM 클라이언트 구분: v1 (기존 onMessageReceived) / v2 (AndroidConfigV2 EAP)
    flavorDimensions += "fcm"
    productFlavors {
        create("v1") {
            dimension = "fcm"
        }
        create("v2") {
            dimension = "fcm"
        }
    }

    defaultConfig {
        applicationId = "com.hyundaiht.fcmtest"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    //Firebase - v1 : 기존 BoM 방식 (onMessageReceived)
    add("v1Implementation", platform(libs.firebase.bom))
    add("v1Implementation", libs.firebase.messaging)
    add("v1Implementation", libs.firebase.analytics)

    //Firebase - v2 : AndroidConfigV2 EAP (onNotificationReceived / onBackgroundSyncReceived)
    //BoM의 messaging 버전을 쓰지 않고 EAP 26.1.0-eap01 (로컬 m2repository) 를 명시
    add("v2Implementation", platform(libs.firebase.bom))
    add("v2Implementation", libs.firebase.messaging.eap)
    add("v2Implementation", libs.firebase.analytics)
}