plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.roy.android.mfa.core"
  compileSdk {
    version = release(37)
  }

  ndkVersion = "28.2.13676358"

  defaultConfig {
    minSdk = 24
    consumerProguardFiles("consumer-rules.pro")
  }

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}
