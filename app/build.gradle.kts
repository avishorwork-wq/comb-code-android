plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "app.combcode"
  compileSdk = 34
  ndkVersion = "26.1.10909125"
  defaultConfig {
    applicationId = "app.combcode.scanner"; minSdk = 26; targetSdk = 36
    versionCode = 20; versionName = "0.1.17"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    ndk { abiFilters += listOf("arm64-v8a") }
    externalNativeBuild { cmake { cppFlags += "-std=c++17 -O3"; arguments += "-DANDROID_STL=c++_shared" } }
  }
  externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
  signingConfigs {
    create("release") {
      // Test-signed unless COMB_KS (keystore path) is provided; the real Play upload key is created only on Avi's go.
      val ks = System.getenv("COMB_KS")
      if (ks != null && file(ks).exists()) { storeFile = file(ks); storePassword = System.getenv("COMB_KS_PASS"); keyAlias = System.getenv("COMB_KS_ALIAS") ?: "comb"; keyPassword = System.getenv("COMB_KS_PASS") }
      else { storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore"); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }
    }
  }
  buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("release") } }
  buildFeatures { compose = true }
  composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
  kotlinOptions { jvmTarget = "17" }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
  implementation(platform("androidx.compose:compose-bom:2024.06.00"))
  implementation("androidx.compose.material3:material3"); implementation("androidx.compose.material:material-ripple"); implementation("androidx.compose.ui:ui"); implementation("androidx.compose.foundation:foundation"); implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
  implementation("androidx.activity:activity-compose:1.9.0")
  implementation("androidx.exifinterface:exifinterface:1.3.7")
  implementation("com.google.android.play:app-update:2.1.0")
  implementation("androidx.fragment:fragment:1.8.1")
  implementation("androidx.camera:camera-camera2:1.3.4"); implementation("androidx.camera:camera-lifecycle:1.3.4")
  implementation("androidx.camera:camera-view:1.3.4"); implementation("androidx.webkit:webkit:1.11.0"); implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
}
dependencies {
  testImplementation("junit:junit:4.13.2")
  androidTestImplementation("androidx.test:runner:1.5.2"); androidTestImplementation("androidx.test:rules:1.5.0"); androidTestImplementation("androidx.test:core:1.5.0")
  androidTestImplementation("androidx.test.ext:junit:1.1.5")
  androidTestImplementation(platform("androidx.compose:compose-bom:2024.06.00")); androidTestImplementation("androidx.compose.ui:ui-test-junit4"); debugImplementation("androidx.compose.ui:ui-test-manifest")
}
