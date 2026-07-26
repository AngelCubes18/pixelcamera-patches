group = "io.github.gamer92000"

patches {
    about {
        name = "Pixel Camera patches"
        description = "Patches for the official Pixel Camera: open captured media in any " +
            "installed gallery instead of requiring Google Photos, and keep Add Me working " +
            "in a re-signed build."
        source = "git@github.com:Gamer92000/pixelcamera-patches.git"
        author = "Gamer92000"
        contact = "na"
        website = "https://github.com/Gamer92000/pixelcamera-patches"
        license = "GPLv3"
    }
}

kotlin {
    compilerOptions {
        // Required: large parts of the patcher API are declared with
        // `context(BytecodePatchContext)` context parameters.
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

// Separate configuration so gson is available at runtime for the
// generatePatchesList task but never bundled into the APK.
val patchListGeneratorClasspath: Configuration by configurations.creating

dependencies {
    compileOnly(libs.gson)
    patchListGeneratorClasspath(libs.gson)

    testImplementation(kotlin("test"))
}

tasks {
    test {
        useJUnitPlatform()
        testLogging { events("passed", "skipped", "failed") }
    }

    register<JavaExec>("generatePatchesList") {
        description = "Build patch bundle with patch list"

        dependsOn(build)

        classpath = sourceSets["main"].runtimeClasspath + patchListGeneratorClasspath
        mainClass.set("app.morphe.util.PatchListGeneratorKt")
    }

    // Used by gradle-semantic-release-plugin.
    publish {
        dependsOn("generatePatchesList")
    }
}
