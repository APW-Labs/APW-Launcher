import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
    id("com.google.devtools.ksp") version "2.3.6"
}

abstract class GenerateProtosTask : Exec() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty
}

val protocTool = configurations.create("protocTool")

val generateLauncherProtos = tasks.register<GenerateProtosTask>("generateLauncherProtos") {
    group = "build"
    description = "Generates Java lite sources from Launcher3 .proto files."

    val protoFiles = fileTree("protos") { include("**/*.proto") }
    inputs.files(protoFiles)
    inputs.files(protocTool)
    outputDir.set(layout.buildDirectory.dir("generated/source/proto/main/java"))

    doFirst {
        val outDir = outputDir.get().asFile
        outDir.deleteRecursively()
        outDir.mkdirs()

        val protocBin = protocTool.singleFile
        protocBin.setExecutable(true)

        val argsList = mutableListOf(
            protocBin.absolutePath,
            "--java_out=lite:${outDir.absolutePath}",
            "-I${file("protos").absolutePath}",
        )
        protoFiles.files.sortedBy { it.absolutePath }.forEach {
            argsList.add(it.absolutePath)
        }
        commandLine(argsList)
    }
}

android {
    namespace = "com.android.launcher3"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "apw.android.launcher3"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "17.0"
        vectorDrawables.useSupportLibrary = true
    }

    buildFeatures {
        buildConfig = false
        aidl = true
        compose = true
    }

    androidResources {
        additionalParameters += listOf(
            "--feature-flags",
            listOf(
                "android.security.app_lock_apis=false",
                "com.android.server.ui_latency_stats.ui_latency_stats_service=false",
                "com.android.window.flags.grant_manage_key_gestures_to_recents=false",
                "com.android.launcher3.show_files_on_home_screen=false",
                "com.android.launcher3.redirect_appwidget_pick_intent_to_quickstep_launcher=false",
            ).joinToString(","),
        )
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles("proguard.flags")
        }
    }

    sourceSets {
        named("main") {
            manifest.srcFile("AndroidManifest-common.xml")
            res.directories.clear()
            res.directories.addAll(listOf("res", "quickstep/res", "compat_res"))
            val srcDirs = listOf(
                "src",
                "src_plugins",
                "shared/src",
                "dagger/src",
                "dagger_overridable/generator/src",
                "modules/concurrent/src",
                "modules/concurrent/src_executor",
                "modules/composelib/src",
                "modules/appfunctions/src",
                "modules/widgetpicker/annotations/src",
                "modules/widgetpicker/component/src",
                "modules/widgetpicker/cui_reporter/src",
                "modules/widgetpicker/data/src",
                "modules/widgetpicker/domain/src",
                "modules/widgetpicker/event_listeners/src",
                "modules/widgetpicker/shared/src",
                "modules/widgetpicker/ui/src",
                "modules/widgetpicker/ui_components/src",
                "modules/widgetpicker/ui_data_types/src",
                "modules/widgetpicker/ui_theme/src",
                "compat_src",
                "platform_frameworks_libs_systemui/iconloaderlib/src",
                "platform_frameworks_libs_systemui/animationlib/src",
                "platform_frameworks_libs_systemui/contextualeducationlib/src",
                "platform_frameworks_libs_systemui/msdllib/src",
                "platform_frameworks_libs_systemui/usertypelib/src",
            )
            java.directories.clear()
            java.directories.addAll(srcDirs)
            kotlin.directories.clear()
            kotlin.directories.addAll(srcDirs)
        }
        named("debug") {
            manifest.srcFile("AndroidManifest.xml")
            java.directories.add("src_build_config/debug")
        }
        named("release") {
            manifest.srcFile("AndroidManifest.xml")
            java.directories.add("src_build_config/release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.java?.addGeneratedSourceDirectory(
            generateLauncherProtos,
            GenerateProtosTask::outputDir,
        )
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

dependencies {
    protocTool("com.google.protobuf:protoc:4.33.4:linux-x86_64@exe")
    implementation(project(":iconloaderlib-res"))
    implementation(project(":animationlib-res"))
    implementation(project(":composelib-res"))
    implementation(project(":widgetpicker-res"))

    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-animation:1.0.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0")
    implementation("androidx.fragment:fragment:1.8.6")
    implementation("androidx.preference:preference:1.2.1")
    implementation("androidx.slice:slice-view:1.0.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.window:window:1.4.0")
    implementation("androidx.lifecycle:lifecycle-common-java8:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-extensions:2.2.0")
    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation("androidx.graphics:graphics-shapes:1.1.0")
    implementation("androidx.appfunctions:appfunctions:1.0.0-alpha09")
    implementation("androidx.appfunctions:appfunctions-service:1.0.0-alpha09")
    ksp("androidx.appfunctions:appfunctions-compiler:1.0.0-alpha09")

    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("com.google.android.material:material:1.14.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:atomicfu:0.28.0")
    implementation("com.google.protobuf:protobuf-javalite:4.33.4")
    implementation("com.google.dagger:dagger:2.59")
    ksp("com.google.dagger:dagger-compiler:2.59")
    implementation("javax.inject:javax.inject:1")
}
