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

dependencies {
    testImplementation(kotlin("test"))
}

// Note: upstream morphe-patches also registers a `generatePatchesList` task that
// runs `app.morphe.util.PatchListGeneratorKt`. That class lives in *their* source
// tree, not in the patcher library, so the task cannot work here. It only emits a
// human-readable patch listing for their website; the .mpp bundle is already
// self-describing - `morphe-desktop list-patches` reads the patches and the
// about metadata straight out of it. `./gradlew build` is all that is needed.

tasks {
    test {
        useJUnitPlatform()
        testLogging { events("passed", "skipped", "failed") }
    }
}
