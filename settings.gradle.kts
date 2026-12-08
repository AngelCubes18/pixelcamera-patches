rootProject.name = "pixelcamera-patches"

pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
        google()
        // baksmali/smali source builds - https://github.com/iBotPeaches/smali
        maven { url = uri("https://jitpack.io") }
    }
}

// The `app.morphe.patches` settings plugin discovers `patches/` and every
// `extensions/<name>/` module automatically; they are not `include`d by hand.
plugins {
    id("app.morphe.patches") version "1.3.3"
}

// The `app.morphe.patches` settings plugin discovers `patches/` and every
// `extensions/<name>/` module automatically; they are not `include`d by hand.
settings {
    extensions {
        defaultNamespace = "app.morphe.extension"

        // Must be an absolute path, otherwise extensions in subfolders cannot
        // find the ProGuard configuration.
        proguardFiles(rootProject.projectDir.resolve("extensions/proguard-rules.pro").toString())
    }
}

// Include the local morphe-patches-gradle-plugin checkout to make the plugin
// implementation available without requiring GitHub Packages credentials.
// This provides the app.morphe.patches plugin from the local source.
includeBuild("C:/Users/cubes/morphe-patches-gradle-plugin") {
    pluginManagement {
        repositories {
            mavenLocal()
            mavenCentral()
            google()
        }
    }
}