plugins {
    id("com.android.library")
}

android {
    namespace = "com.android.launcher3.icons"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        named("main") {
            res.directories.clear()
            res.directories.addAll(
                listOf("../platform_frameworks_libs_systemui/iconloaderlib/res")
            )
        }
    }
}
