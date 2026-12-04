plugins {
  alias(libs.plugins.android.application)
}

android {
  namespace = "com.roy.android.mfa"
  compileSdk {
    version = release(37)
  }

  defaultConfig {
    applicationId = "com.roy.android.mfa"
    minSdk = 24
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val publicSigning = signingConfigs.create("public") {
    storeFile = rootProject.file("signing/roy_pub.jks")
    storePassword = "Aa123456."
    keyAlias = "Roy"
    keyPassword = "Aa123456."
  }

  buildTypes {
    debug {
      signingConfig = publicSigning
    }
    release {
      signingConfig = publicSigning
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
    dataBinding = true
  }
}

dependencies {
  implementation(project(":lib_core"))
  implementation(libs.activity.ktx)
  implementation(libs.appcompat)
  implementation(libs.camera.camera2)
  implementation(libs.camera.lifecycle)
  implementation(libs.camera.view)
  implementation(libs.concurrent.futures.ktx)
  implementation(libs.zxing)
  implementation(libs.lifecycle.runtime.ktx)
  implementation(libs.lifecycle.viewmodel.ktx)
  implementation(libs.recyclerview)
  implementation(libs.material)
  androidTestImplementation(libs.junit)
  androidTestImplementation(libs.ext.junit)
}
