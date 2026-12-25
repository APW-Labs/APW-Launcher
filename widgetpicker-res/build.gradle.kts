plugins {
    id("com.android.library")
}

android {
    namespace = "com.android.launcher3.widgetpicker"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        named("main") {
            res.directories.clear()
            res.directories.addAll(
                listOf("../modules/widgetpicker/ui_components/res")
            )
        }
    }
}
