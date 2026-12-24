plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    // Cinora's permanent app ID. Never change it after release, or phones can't take updates.
    applicationId = "app.cinora"
    minSdk = 24
    targetSdk = 36
    // Version: versionCode = major * 10000 + minor * 100 + patch. Raise both for every release.
    versionCode = 10301
    versionName = "1.3"
    buildConfigField("String", "CODENAME", "\"Dopamine\"")
    // Which commit this build came from, so crash reports can be matched with their decoding file.
    buildConfigField("String", "GIT_SHA", "\"${(System.getenv("GITHUB_SHA") ?: "local").take(7)}\"")

    // Real phones only: dropping x86 builds shrinks the native QuickJS payload.
    ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      // Cinora's own release key (different from Plexo's). Every release must use this same key.
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/cinora-release.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS") ?: "cinora"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  packaging {
    jniLibs {
      // Clean board's model runner only for 64-bit phones (keeps the app small);
      // 32-bit phones use the simpler motion-based Clean board instead.
      excludes += "lib/armeabi-v7a/libtensorflowlite_jni.so"
      excludes += "lib/x86/libtensorflowlite_jni.so"
      excludes += "lib/x86_64/libtensorflowlite_jni.so"
      // Store native code compressed so the APK file stays small.
      useLegacyPackaging = true
    }
    resources {
      // Files nothing reads at run time: library licences and version stamps, protobuf schema
      // sources, Kotlin reflection data (no kotlin-reflect here), debugger data, unused Rhino translations.
      excludes += listOf(
        "META-INF/*.version", "META-INF/**/LICENSE*", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module",
        "META-INF/version-control-info.textproto", "META-INF/com/android/build/gradle/app-metadata.properties",
        "google/protobuf/*.proto", "kotlin/**.kotlin_builtins", "DebugProbesKt.bin",
        "org/mozilla/javascript/resources/Messages_*.properties", "okhttp3/internal/publicsuffix/NOTICE"
      )
    }
  }

  // Menus are in English; library texts are kept in English and Hindi only.
  androidResources { localeFilters += listOf("en", "hi") }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Test builds install as a separate "Cinora (test)" app, so they never clash with releases.
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-test"
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    isCoreLibraryDesugaringEnabled = true
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // Smart pause (Experimental Lab): the front camera, frames only, nothing recorded.
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  // Face and eyes on the phone, through Google Play services (small; the model downloads once).
  implementation("com.google.android.gms:play-services-mlkit-face-detection:17.1.0")
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.effect)
  implementation(libs.androidx.media3.session)
  implementation(libs.kotlinx.serialization.json)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
  implementation(libs.newpipe.extractor)
  // Joins 4K/8K AV1 and VP9 downloads with their sound (pure Kotlin/Java, small).
  implementation("androidx.media3:media3-muxer:1.5.1")
  // Applies the baseline profile (src/main/baseline-prof.txt) when the APK is installed, so the
  // app's code is compiled ahead of time instead of running slowly until Android gets round to it.
  implementation("androidx.profileinstaller:profileinstaller:1.4.1")
  // Study mode's Clean board: runs the small person-finding model (downloaded on first use, not bundled).
  implementation("org.tensorflow:tensorflow-lite:2.16.1")
  implementation(libs.okhttp)
  implementation(libs.quickjs.android)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
