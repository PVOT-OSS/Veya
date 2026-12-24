// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

import com.android.build.api.artifact.SingleArtifact
import java.security.MessageDigest

plugins {
    alias(libs.plugins.pvot.android.application)
    alias(libs.plugins.pvot.android.compose)
    alias(libs.plugins.pvot.hilt)
    alias(libs.plugins.dependency.guard)
}

dependencyGuard {
    configuration("standardReleaseRuntimeClasspath")
    configuration("pvotosReleaseRuntimeClasspath")
}

android {
    namespace = "org.prauga.assistant"

    buildFeatures { buildConfig = true }

    testOptions { unitTests.isIncludeAndroidResources = true }

    // The understanding model's encoders are memory-mapped straight from the APK.
    androidResources { noCompress += "tflite" }

    defaultConfig {
        applicationId = "org.prauga.assistant"
        versionCode = rootProject.extra["versionCode"] as Int
        versionName = rootProject.extra["versionName"] as String
    }

    // `standard` runs on any Android phone; `pvotos` ships inside Pvot OS as a privileged app and
    // adds only what the OS grants such an app.
    flavorDimensions += "os"
    productFlavors {
        create("standard") {
            dimension = "os"
            isDefault = true
        }
        create("pvotos") { dimension = "os" }
    }

    buildTypes {
        debug { applicationIdSuffix = ".dev" }
        release {
            optimization { enable = true }
            // LiteRT-LM ships no 32-bit library and x86_64 is only for emulators: phones get arm64.
            ndk { abiFilters += "arm64-v8a" }
        }
        // A release that can be installed and profiled, for :macrobenchmark only.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".bench"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
}

dependencies {
    implementation(libs.pvot.cloud.sdk.agent)
    implementation(project(":memory-engine"))
    implementation(project(":platform:android"))
    implementation(project(":platform:binder"))
    implementation(project(":capabilities"))
    implementation(project(":inference:litert"))
    implementation(project(":inference:writer"))
    implementation(project(":speech:android"))
    implementation(libs.timber)
    implementation(libs.androidx.tracing)
    implementation(libs.pvot.design.system)
    implementation(libs.pvot.core.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

/**
 * Copies Veya's understanding model into the app's assets under `model/`, checking every file
 * against the release's `SHA256SUMS`. Without a release there (or with `-Pveya.modelDir=`), Veya is
 * built without the model and keeps to its phrase rules, with a warning; with
 * `-Pveya.requireModel=true`, as store builds set, a missing model fails the build instead.
 */
abstract class BundleUnderstandingModel : DefaultTask() {
    @get:Input abstract val source: Property<String>

    @get:Input abstract val required: Property<Boolean>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val files: ConfigurableFileCollection

    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun bundle() {
        val target = output.get().asFile.resolve("model")
        target.deleteRecursively()
        val release = File(source.get())
        val sums = release.resolve("SHA256SUMS")
        if (source.get().isEmpty() || !sums.isFile) {
            val missing = "No understanding model in '${source.get()}'"
            if (required.get()) throw GradleException("$missing, and veya.requireModel is set")
            logger.warn("$missing: building without it, on phrase rules only")
            return
        }
        target.mkdirs()
        sums
            .readLines()
            .filter { it.isNotBlank() }
            .forEach { line ->
                val hash = line.substringBefore(' ')
                val name = line.substringAfter(' ').trimStart(' ', '*')
                val file = release.resolve(name)
                if (!file.isFile) throw GradleException("$name is listed in $sums but missing")
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != hash) throw GradleException("$name does not match $sums")
                file.copyTo(target.resolve(name), overwrite = true)
            }
        sums.copyTo(target.resolve(sums.name), overwrite = true)
    }
}

val modelSource =
    providers
        .gradleProperty("veya.modelDir")
        .orElse(
            listOf("Veya-model", "../Veya-model")
                .map { "$it/models/0.2.6" }
                .firstOrNull { rootProject.file("$it/SHA256SUMS").exists() }
                ?: "../Veya-model/models/0.2.6",
        )
        .map { if (it.isEmpty()) it else rootProject.file(it).absolutePath }

val bundleUnderstandingModel =
    tasks.register<BundleUnderstandingModel>("bundleUnderstandingModel") {
        source.set(modelSource)
        required.set(
            providers.gradleProperty("veya.requireModel").map { it.toBoolean() }.orElse(false),
        )
        files.from(
            modelSource.map {
                if (it.isEmpty()) files()
                else fileTree(it) { include("SHA256SUMS", "*.json", "veya-*.tflite") }
            },
        )
        output.set(layout.buildDirectory.dir("generated/understanding-model"))
    }

/** Fails the build when a variant's merged manifest asks for a permission it must never hold. */
abstract class CheckPermissions : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:Input abstract val forbidden: SetProperty<String>

    @get:OutputFile abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val asked =
            Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
                .findAll(manifest.get().asFile.readText())
                .map { it.groupValues[1] }
                .toSet()
        val wrong = asked.intersect(forbidden.get())
        if (wrong.isNotEmpty()) throw GradleException("$name: never request $wrong")
        report.get().asFile.writeText(asked.sorted().joinToString("\n"))
    }
}

/** Veya never goes online; only the Pvot OS build may hold what a privileged app is granted. */
val neverAnyBuild = setOf("android.permission.INTERNET")
val onlyPvotOs =
    setOf(
        "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.EXECUTE_APP_FUNCTIONS",
        "android.permission.READ_SEARCH_INDEXABLES",
    )

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(
        bundleUnderstandingModel,
        BundleUnderstandingModel::output,
    )
    val suffix = variant.name.replaceFirstChar { it.uppercaseChar() }
    val check =
        tasks.register<CheckPermissions>("check${suffix}Permissions") {
            manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            forbidden.set(
                if (variant.flavorName == "pvotos") neverAnyBuild else neverAnyBuild + onlyPvotOs,
            )
            report.set(layout.buildDirectory.file("permissions/${variant.name}.txt"))
        }
    tasks.matching { it.name == "assemble$suffix" }.configureEach { dependsOn(check) }
}

// Flavours leave the app without `lintDebug`; the gate's `lintDebug` checks both builds.
tasks.register("lintDebug") { dependsOn("lintStandardDebug", "lintPvotosDebug") }
