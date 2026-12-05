import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties
import java.util.zip.GZIPInputStream
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

abstract class BundleLatestRcloneTask : DefaultTask() {
  @get:Input
  abstract val forceRefresh: Property<Boolean>

  @get:OutputDirectory
  abstract val jniLibsDir: DirectoryProperty

  @get:OutputDirectory
  abstract val assetsDir: DirectoryProperty

  @TaskAction
  fun bundle() {
    val refresh = forceRefresh.getOrElse(false)
    val jniBase = jniLibsDir.get().asFile
    val assetsBase = assetsDir.get().asFile
    assetsBase.mkdirs()

    val abiMap = mapOf(
      "arm64-v8a" to "rclone-android-21-armv8a.gz",
      "armeabi-v7a" to "rclone-android-21-armv7a.gz",
      "x86_64" to "rclone-android-21-x64.gz",
      "x86" to "rclone-android-21-x86.gz"
    )
    val metaFile = File(assetsBase, "rclone_meta.properties")
    val existingAbisReady = abiMap.keys.all { abi ->
      val so = File(jniBase, "$abi/librclone.so")
      so.exists() && so.length() > 1024L
    }
    val existingVersion = if (metaFile.exists()) {
      Properties().apply { metaFile.inputStream().use { load(it) } }.getProperty("version")?.trim()
    } else {
      null
    }

    fun fetchText(urlStr: String): String? {
      return try {
        val conn = (URI.create(urlStr).toURL().openConnection() as HttpURLConnection).apply {
          connectTimeout = 2000
          readTimeout = 3000
          instanceFollowRedirects = true
          setRequestProperty("User-Agent", "Rover-Android-Builder/1.0")
        }
        if (conn.responseCode in 200..299) {
          conn.inputStream.bufferedReader().use { it.readText().trim() }
        } else null
      } catch (_: Exception) {
        null
      }
    }

    fun downloadGunzip(urlStr: String, destFile: java.io.File): Boolean {
      return try {
        val conn = (URI.create(urlStr).toURL().openConnection() as HttpURLConnection).apply {
          connectTimeout = 6000
          readTimeout = 20000
          instanceFollowRedirects = true
          setRequestProperty("User-Agent", "Rover-Android-Builder/1.0")
        }
        if (conn.responseCode in 200..299) {
          destFile.parentFile.mkdirs()
          val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
          GZIPInputStream(conn.inputStream.buffered()).use { gzip ->
            FileOutputStream(tmpFile).use { out ->
              gzip.copyTo(out)
            }
          }
          if (tmpFile.length() > 1024L) {
            tmpFile.setExecutable(true, false)
            if (destFile.exists()) destFile.delete()
            tmpFile.renameTo(destFile)
            true
          } else {
            tmpFile.delete()
            false
          }
        } else false
      } catch (_: Exception) {
        false
      }
    }

    val rawVersion = fetchText("https://downloads.rclone.org/version.txt")
      ?: fetchText("https://beta.rclone.org/version.txt")
    val remoteVersion = rawVersion
      ?.split(Regex("\\s+"))
      ?.firstOrNull { it.startsWith("v") }
    val versionChanged = remoteVersion != null && remoteVersion != existingVersion

    if (!refresh && existingAbisReady && metaFile.exists() && !versionChanged) {
      logger.lifecycle(
        "Rover rclone bundler: using cached ${existingVersion ?: "latest"} " +
          "(check=${remoteVersion ?: "offline"})"
      )
      return
    }

    val versionToken = remoteVersion ?: existingVersion ?: "latest"
    val mustRedownloadAll = refresh || versionChanged

    var bundledAbis = 0
    for ((abi, artifact) in abiMap) {
      val dest = File(jniBase, "$abi/librclone.so")
      if (!mustRedownloadAll && dest.exists() && dest.length() > 1024L) {
        bundledAbis++
        continue
      }
      val candidateUrls = buildList {
        if (versionToken != "latest") {
          add("https://downloads.rclone.org/$versionToken/testbuilds/$artifact")
          add("https://beta.rclone.org/$versionToken/testbuilds/$artifact")
        }
        add("https://beta.rclone.org/rclone-beta-latest-$artifact")
        add("https://beta.rclone.org/testbuilds/$artifact")
      }
      var downloaded = false
      for (candidate in candidateUrls) {
        if (downloadGunzip(candidate, dest)) {
          downloaded = true
          break
        }
      }
      if (downloaded || (dest.exists() && dest.length() > 1024L)) {
        bundledAbis++
      }
    }

    val nextMetaContent = "version=$versionToken\nbundledAbis=$bundledAbis\n"
    if (!metaFile.exists() || metaFile.readText() != nextMetaContent) {
      metaFile.writeText(nextMetaContent)
    }
    logger.lifecycle("Rover rclone bundler: version=$versionToken, bundledAbis=$bundledAbis/4")
  }
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    val versionPropsText = providers.fileContents(
      rootProject.layout.projectDirectory.file("version.properties")
    ).asText.orNull.orEmpty()
    val versionProps = Properties().apply {
      if (versionPropsText.isNotBlank()) {
        load(StringReader(versionPropsText))
      }
    }
    val semverMajor = versionProps.getProperty("VERSION_MAJOR", "1").trim().toInt()
    val semverMinor = versionProps.getProperty("VERSION_MINOR", "0").trim().toInt()
    val semverPatch = versionProps.getProperty("VERSION_PATCH", "0").trim().toInt()
    val propVersionCode = versionProps.getProperty("VERSION_CODE", "1").trim().toInt()

    val resolvedVersionName = (project.findProperty("versionName") as? String)
      ?.takeIf { it.isNotBlank() }
      ?: "$semverMajor.$semverMinor.$semverPatch"
    val resolvedVersionCode = (project.findProperty("versionCode") as? String)
      ?.toIntOrNull()
      ?: propVersionCode

    applicationId = "com.aistudio.rover.mklpqz"
    minSdk = 24
    targetSdk = 36
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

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
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

val refreshRcloneRequested = (project.findProperty("refreshRclone") as? String)?.toBooleanStrictOrNull() == true

androidComponents {
  onVariants { variant ->
    val capName = variant.name.replaceFirstChar { it.uppercase() }
    val bundleTask = tasks.register<BundleLatestRcloneTask>("bundleLatestRclone$capName") {
      group = "rclone"
      description = "Fetches and bundles the latest rclone native library for $capName."
      forceRefresh.set(refreshRcloneRequested)
      outputs.upToDateWhen { false }
    }
    variant.sources.jniLibs?.addGeneratedSourceDirectory(
      bundleTask,
      BundleLatestRcloneTask::jniLibsDir
    )
    variant.sources.assets?.addGeneratedSourceDirectory(
      bundleTask,
      BundleLatestRcloneTask::assetsDir
    )
  }
}

abstract class RobolectricOfflineArgsProvider : CommandLineArgumentProvider {
  @get:Internal
  abstract val depsDir: DirectoryProperty

  override fun asArguments(): Iterable<String> = listOf(
    "-Drobolectric.offline=true",
    "-Drobolectric.dependency.dir=${depsDir.get().asFile.absolutePath}"
  )
}

val robolectricSdk29Deps by configurations.creating {
  isCanBeConsumed = false
  isCanBeResolved = true
  isTransitive = false
}

val robolectricDepsDir = layout.buildDirectory.dir("robolectric-deps")

val prepareRobolectricDeps by tasks.registering(Sync::class) {
  from(robolectricSdk29Deps)
  into(robolectricDepsDir)
}

tasks.withType<Test>().configureEach {
  dependsOn(prepareRobolectricDeps)
  jvmArgumentProviders.add(
    objects.newInstance(RobolectricOfflineArgsProvider::class.java).apply {
      depsDir.set(robolectricDepsDir)
    }
  )
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.browser)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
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
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.session)
  implementation(libs.coil.compose)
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
  implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.play.services.auth)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.work.testing)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  robolectricSdk29Deps("org.robolectric:android-all-instrumented:10-robolectric-5803371-i7")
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
