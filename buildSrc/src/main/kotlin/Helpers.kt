import com.android.build.api.dsl.ApplicationExtension
import com.android.build.gradle.AbstractAppExtension
import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.getByName
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmOptions
import java.util.Base64
import java.util.Properties
import java.util.zip.ZipFile
import kotlin.system.exitProcess

private val Project.android get() = extensions.getByName<ApplicationExtension>("android")

private lateinit var localProperties: Properties

fun Project.requireMetadata(): Properties = Properties().apply {
    rootProject.file("nb4a.properties").inputStream().use { load(it) }
}

fun Project.requiredAbis(): List<String> {
    val override = System.getenv("TSUKIMIBOX_ABIS")
    if (!override.isNullOrBlank()) {
        return override.split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }
    }
    val armOnly = System.getenv("TSUKIMIBOX_ARM_ONLY") == "1"
    return if (armOnly) listOf("arm64-v8a", "armeabi-v7a") else listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
}

// Packaging an ABI split without its native libraries yields an installable but unusable APK,
// so fail the build early instead of publishing an empty shell.
fun Project.verifyNativeLibraries() {
    if (System.getenv("TSUKIMIBOX_SKIP_NATIVE_CHECK") == "1") {
        logger.warn("Skipping native library verification (TSUKIMIBOX_SKIP_NATIVE_CHECK=1)")
        return
    }
    val abis = requiredAbis()
    val aar = rootProject.file("app/libs/libcore.aar")
    if (!aar.isFile) {
        throw GradleException("${aar.name} is missing; run `./run lib core` before packaging.")
    }
    val aarEntries = ZipFile(aar).use { zip ->
        zip.entries().asSequence().associate { it.name to it.size }
    }
    abis.forEach { abi ->
        val entry = "jni/$abi/libgojni.so"
        if ((aarEntries[entry] ?: 0L) <= 0L) {
            throw GradleException("${aar.name} misses $entry; the gomobile bind did not produce $abi.")
        }
        val library = rootProject.file("app/executableSo/$abi/libsingbox.so")
        if (!library.isFile || library.length() <= 0L) {
            throw GradleException("${library.path} is missing; the sing-box core did not build for $abi.")
        }
    }
    logger.lifecycle("Native libraries verified for ${abis.joinToString()}")
}

fun Project.requireLocalProperties(): Properties {
    if (!::localProperties.isInitialized) {
        localProperties = Properties()

        val base64 = System.getenv("LOCAL_PROPERTIES")
        if (!base64.isNullOrBlank()) {

            localProperties.load(Base64.getDecoder().decode(base64).inputStream())
        } else if (project.rootProject.file("local.properties").exists()) {
            localProperties.load(rootProject.file("local.properties").inputStream())
        }
    }
    return localProperties
}

fun Project.setupCommon() {
    android.apply {
        buildToolsVersion = "35.0.1"
        compileSdk = 35
        defaultConfig {
            minSdk = 21
            targetSdk = 35
        }
        buildTypes {
            getByName("release") {
                isMinifyEnabled = true
            }
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_1_8
            targetCompatibility = JavaVersion.VERSION_1_8
        }
        (android as ExtensionAware).extensions.getByName<KotlinJvmOptions>("kotlinOptions").apply {
            jvmTarget = JavaVersion.VERSION_1_8.toString()
        }
        lint {
            showAll = true
            checkAllWarnings = true
            checkReleaseBuilds = true
            warningsAsErrors = true
            textOutput = project.file("build/lint.txt")
            htmlOutput = project.file("build/lint.html")
        }
        packaging {
            resources.excludes.addAll(
                listOf(
                    "**/*.kotlin_*",
                    "/META-INF/*.version",
                    "/META-INF/native/**",
                    "/META-INF/native-image/**",
                    "/META-INF/INDEX.LIST",
                    "DebugProbesKt.bin",
                    "com/**",
                    "org/**",
                    "**/*.java",
                    "**/*.proto",
                    "okhttp3/**"
                )
            )
        }
        (this as? AbstractAppExtension)?.apply {
            buildTypes {
                getByName("release") {
                    isShrinkResources = true
                    if ((System.getenv("TSUKIMIBOX_MINIFY") ?: System.getenv("nkmr_minify")) == "0") {
                        isShrinkResources = false
                        isMinifyEnabled = false
                    }
                }
                getByName("debug") {
                    applicationIdSuffix = "debug"
                    debuggable(true)
                    jniDebuggable(true)
                }
            }
            applicationVariants.forEach { variant ->
                variant.outputs.forEach {
                    it as BaseVariantOutputImpl
                    it.outputFileName = it.outputFileName
                        .replace("-release", "")
                        .replace("-oss", "")
                        .replace("app", "${project.name}-" + variant.versionName)
                }
            }
        }
    }
}

fun Project.setupAppCommon() {
    setupCommon()

    val lp = requireLocalProperties()
    val keystorePwd = lp.getProperty("KEYSTORE_PASS") ?: System.getenv("KEYSTORE_PASS")
    val alias = lp.getProperty("ALIAS_NAME") ?: System.getenv("ALIAS_NAME")
    val pwd = lp.getProperty("ALIAS_PASS") ?: System.getenv("ALIAS_PASS")

    android.apply {
        if (keystorePwd != null) {
            signingConfigs {
                create("release") {
                    storeFile = rootProject.file("release.keystore")
                    storePassword = keystorePwd
                    keyAlias = alias
                    keyPassword = pwd
                }
            }
        }
        buildTypes {
            val key = signingConfigs.findByName("release")
            if (key != null) {
                getByName("release").signingConfig = key
                getByName("debug").signingConfig = key
            }
        }
    }
}

fun Project.setupApp() {
    val pkgName = requireMetadata().getProperty("PACKAGE_NAME")
    val verName = requireMetadata().getProperty("VERSION_NAME")
    // VERSION_CODE 每发一版 +1；乘 5 是历史槽位规则（每个版本预留 5 个 versionCode），
    // 保证同版本内多次热修也能递增。改这里等于改变已发布版本的 versionCode 序列。
    val versionCodeSlot = 5
    val verCode = (requireMetadata().getProperty("VERSION_CODE").toInt()) * versionCodeSlot
    android.apply {
        defaultConfig {
            applicationId = pkgName
            versionCode = verCode
            versionName = verName
            buildConfigField("String", "PRE_VERSION_NAME", "\"\"")
        }
    }
    setupAppCommon()

    android.apply {
        this as AbstractAppExtension

        buildTypes {
            getByName("release") {
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    file("proguard-rules.pro")
                )
            }
        }

        splits.abi {
            reset()
            isEnable = true
            isUniversalApk = false
            for (abi in requiredAbis()) {
                include(abi)
            }
        }

        flavorDimensions += "vendor"
        productFlavors {
            create("oss")
            create("fdroid")
            create("play")
            create("preview") {
                buildConfigField(
                    "String",
                    "PRE_VERSION_NAME",
                    "\"${requireMetadata().getProperty("PRE_VERSION_NAME")}\""
                )
            }
        }

        applicationVariants.all {
            outputs.all {
                this as BaseVariantOutputImpl
                val isPreview = outputFileName.contains("-preview")
                outputFileName = if (isPreview) {
                    outputFileName
                        .replace("-release", "")
                        .replace("-preview", "")
                        .replace(
                            project.name,
                            "TsukimiBox-" + requireMetadata().getProperty("PRE_VERSION_NAME")
                        )
                } else {
                    outputFileName
                        .replace("-release", "")
                        .replace("-oss", "")
                        .replace(project.name, "TsukimiBox-$versionName")
                }
            }
        }

        for (abi in listOf("Arm64", "Arm", "X64", "X86")) {
            tasks.create("assemble" + abi + "FdroidRelease") {
                dependsOn("assembleFdroidRelease")
            }
        }

        sourceSets.getByName("main").apply {
            jniLibs.srcDir("executableSo")
        }
    }

    tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }
        .configureEach { doFirst { verifyNativeLibraries() } }
}