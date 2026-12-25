plugins {
    id("com.android.library")
}

android {
    namespace = "com.android.app.animation"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        named("main") {
            res.directories.clear()
            res.directories.addAll(
                listOf("../platform_frameworks_libs_systemui/animationlib/res")
            )
        }
    }
}
