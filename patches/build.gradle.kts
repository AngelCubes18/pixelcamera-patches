group = "app.morphe"

patches {
    about {
        name = "Pixel Camera third-party gallery patches"
        description = "Lets the Pixel Camera camera-roll thumbnail open captured media in any installed gallery."
        source = "git@github.com:julianimhof/morphe-patches-pixelcamera.git"
        author = "julianimhof"
        contact = "na"
        website = "na"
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
