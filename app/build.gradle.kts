// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.androidApplication)
  alias(libs.plugins.kotlinCompose)
  alias(libs.plugins.ktfmt)
  alias(libs.plugins.sonar)
  alias(libs.plugins.googleServices)
  id("jacoco")
}

// MAJOR.MINOR, bumped by hand once each milestone is released
val baseVersion = "0.3" // 0.1 for M1, 0.2 for M2, 0.3 for M3, 1.0 for the final version
// Release number, set by release.yml only: it goes up with each run, so each APK installs over
// the previous one. Null in CI and on a personal computer.
val releaseNumber = System.getenv("RELEASE_NUMBER")?.toInt()

android {
  namespace = "com.github.se.oncompanion"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.github.se.oncompanion"
    minSdk = 28
    targetSdk = 34
    versionCode = releaseNumber ?: 1
    versionName = if (releaseNumber != null) "$baseVersion.$releaseNumber" else "$baseVersion-dev"

    // Connects instrumented tests to the Firebase emulators (never the production project)
    testInstrumentationRunner = "com.github.se.oncompanion.utils.OncompanionTestRunner"
    vectorDrawables { useSupportLibrary = true }
  }

  // Release key, given by CI from GitHub secrets. Without it the release build stays unsigned
  // (local builds, PRs from forks). Its SHA-1 is registered in Firebase for Google Sign-In.
  val releaseKeystore = System.getenv("RELEASE_KEYSTORE_PATH")
  signingConfigs {
    if (releaseKeystore != null) {
      create("release") {
        storeFile = file(releaseKeystore)
        storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("RELEASE_KEY_ALIAS")
        keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    release {
      signingConfig = signingConfigs.findByName("release")
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
          getDefaultProguardFile("proguard-android-optimize.txt"),
          "proguard-rules.pro",
      )
    }

    debug {
      enableUnitTestCoverage = true
      enableAndroidTestCoverage = true
    }
  }

  testCoverage { jacocoVersion = "0.8.11" }

  buildFeatures { compose = true }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
    }
  }

  // Robolectric needs to be run only in debug. But its tests are placed in the shared source set
  // (test)
  // The next lines transfers the src/test/* from shared to the testDebug one
  //
  // This prevent errors from occurring during unit tests
  sourceSets.getByName("testDebug") {
    val test = sourceSets.getByName("test")

    java.directories.clear()
    java.directories.addAll(test.java.directories)
    res.directories.clear()
    res.directories.addAll(test.res.directories)
    resources.directories.clear()
    resources.directories.addAll(test.resources.directories)
  }

  sourceSets.getByName("test") {
    java.directories.clear()
    res.directories.clear()
    resources.directories.clear()
  }
}

// With AGP 9+ the JVM target is set outside the Android block.
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

sonar {
  properties {
    property("sonar.projectKey", "Oncompanion_Oncompanion")
    property("sonar.projectName", "Oncompanion")
    property("sonar.organization", "oncompanion")
    property("sonar.host.url", "https://sonarcloud.io")
    // Comma-separated paths to the various directories containing the *.xml JUnit report files.
    // Each path may be absolute or relative to the project base directory.
    property(
        "sonar.junit.reportPaths",
        "${project.layout.buildDirectory.get()}/test-results/testDebugUnitTest/",
    )
    // Paths to xml files with Android Lint issues. If the main flavor is changed, this file will
    // have to be changed too.
    property(
        "sonar.androidLint.reportPaths",
        "${project.layout.buildDirectory.get()}/reports/lint-results-debug.xml",
    )
    // Paths to JaCoCo XML coverage report files.
    property(
        "sonar.coverage.jacoco.xmlReportPaths",
        "${project.layout.buildDirectory.get()}/reports/jacoco/jacocoTestReport/jacocoTestReport.xml",
    )
    property("sonar.exclusions", "**/google-services.json")
    property("sonar.coverage.exclusions", "**/ui/theme/**")
  }
}

// Some test libraries (Espresso/Kaspresso) bring the old `protobuf-lite`, which clashes with the
// `protobuf-javalite` Firestore needs (NoSuchMethodError when Firestore runs in tests).
configurations.configureEach { exclude(group = "com.google.protobuf", module = "protobuf-lite") }

// Robolectric's Android jars: Gradle downloads them with its retries, caches them and locks
// them in gradle.lockfile, instead of Robolectric fetching them itself from Maven with no retry.
// One configuration per jar: they are versions of the same module, which one
// configuration would resolve to the newest only. Not testRuntimeOnly: on the test classpath they
// would clash with android.jar.
val robolectricAndroidJars =
    libs.bundles.robolectric.android.get().map { jar ->
      // e.g. robolectricAndroid12_1 for 12.1-robolectric-8229987-i7
      val android = jar.version!!.substringBefore("-").replace(".", "_")
      configurations.create("robolectricAndroid$android") {
        isCanBeConsumed = false
        isTransitive = false
        dependencies.add(project.dependencies.create(jar))
      }
    }
val copyRobolectricAndroidJars by
    tasks.registering(Sync::class) {
      from(robolectricAndroidJars)
      into(layout.buildDirectory.dir("robolectric-jars"))
    }

// When a library is used both by robolectric and connected tests, use this function
fun DependencyHandlerScope.globalTestImplementation(dep: Any) {
  androidTestImplementation(dep)
  testImplementation(dep)
}

dependencies {
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  // Prescription scan: camera preview and capture
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.compose)
  // Prescription scan: reads the photo's text on the device, with the model bundled in the
  // app so it works offline from the first scan
  implementation(libs.mlkit.text.recognition)
  // Reads the photo's EXIF orientation more reliably than the platform version (already in the
  // app through CameraX)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.appcompat)
  implementation(libs.material)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(platform(libs.compose.bom))
  testImplementation(libs.junit)
  globalTestImplementation(libs.androidx.junit)
  globalTestImplementation(libs.androidx.espresso.core)
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.auth)
  implementation(libs.firebase.appcheck)
  debugImplementation(libs.firebase.appcheck.debug)
  releaseImplementation(libs.firebase.appcheck.playintegrity)
  implementation(libs.firebase.firestore)
  // Kotlin coroutines: await() on Firebase tasks, and test utilities
  implementation(libs.kotlinx.coroutines.play.services)
  globalTestImplementation(libs.kotlinx.coroutines.test)
  // Sign in with Google through Android's Credential Manager
  implementation(libs.credentials)
  implementation(libs.credentials.play.services.auth)
  implementation(libs.googleid)

  // ------------- Jetpack Compose ------------------
  val composeBom = platform(libs.compose.bom)
  implementation(composeBom)
  globalTestImplementation(composeBom)

  implementation(libs.compose.ui)
  implementation(libs.compose.ui.graphics)
  // Material Design 3
  implementation(libs.compose.material3)
  implementation(libs.compose.material.icons.core)
  // Integration with activities
  implementation(libs.compose.activity)
  // Integration with ViewModels
  implementation(libs.compose.viewmodel)
  // Navigation
  implementation(libs.navigation.compose)
  globalTestImplementation(libs.navigation.testing)
  // Android Studio Preview support
  implementation(libs.compose.preview)
  debugImplementation(libs.compose.tooling)
  // UI Tests
  globalTestImplementation(libs.compose.test.junit)
  debugImplementation(libs.compose.test.manifest)

  // --------- Kaspresso test framework ----------
  globalTestImplementation(libs.kaspresso)
  globalTestImplementation(libs.kaspresso.compose)

  // ----------       Robolectric     ------------
  testImplementation(libs.robolectric)
}

tasks.withType<Test> {
  // Robolectric reads its Android jars from the folder Gradle filled and never downloads anything:
  // a missing one fails at once with its name
  val jars = copyRobolectricAndroidJars.map { it.destinationDir }
  inputs
      .files(copyRobolectricAndroidJars)
      .withPropertyName("robolectricAndroidJars")
      .withPathSensitivity(PathSensitivity.NAME_ONLY)
  systemProperty("robolectric.offline", "true")
  jvmArgumentProviders.add(
      CommandLineArgumentProvider {
        listOf("-Drobolectric.dependency.dir=${jars.get().absolutePath}")
      }
  )

  // Configure Jacoco for each tests
  configure<JacocoTaskExtension> {
    isIncludeNoLocationClasses = true
    excludes = listOf("jdk.internal.*")
  }
}

tasks.register("jacocoTestReport", JacocoReport::class) {
  group = "verification"
  description = "Merges the unit and connected test coverage into the report SonarCloud reads."
  mustRunAfter("testDebugUnitTest", "connectedDebugAndroidTest")

  reports {
    xml.required = true
    html.required = true
  }

  val fileFilter =
      listOf(
          "**/R.class",
          "**/R$*.class",
          "**/BuildConfig.*",
          "**/Manifest*.*",
          "**/*Test*.*",
          "android/**/*.*",
      )

  // With AGP 9+ (built-in Kotlin), compiled Kotlin classes are no longer in tmp/kotlin-classes
  val debugTree =
      fileTree(
          "${project.layout.buildDirectory.get()}/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"
      ) {
        exclude(fileFilter)
      }

  val mainSrc = "${project.layout.projectDirectory}/src/main/java"
  sourceDirectories.setFrom(files(mainSrc))
  classDirectories.setFrom(files(debugTree))
  executionData.setFrom(
      fileTree(project.layout.buildDirectory.get()) {
        include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
        include("outputs/code_coverage/debugAndroidTest/connected/*/coverage.ec")
      }
  )
}
