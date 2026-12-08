/*
 * Copyright 2026
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.morphe.patches.pixelcamera.gallery

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags

/**
 * Google Photos' package name.
 *
 * This is matched, never emitted. The patch removes Pixel Camera's dependency
 * on this package; the replacement intent names no package at all.
 */
internal const val PHOTOS_PACKAGE_NAME = "com.google.android.apps.photos"

/*
 * Pixel Camera is R8-obfuscated: every class and method on this path has a
 * one-to-three letter name that changes on each release (in 10.4.117 the two
 * targets happen to be `Liho;->e(...)` and `Liho;->b(...)`). None of that is
 * fingerprinted. Both fingerprints below identify their method purely by
 * structure: access flags, return type, parameter types, and an ordered set of
 * framework calls and string constants that the method must contain.
 */

/**
 * The single funnel through which every camera-roll thumbnail launch passes.
 *
 * In 10.4.117.936816638.14 this is:
 *
 * ```
 * .method public final e(Landroid/content/Intent;Landroid/view/View;Landroid/graphics/Bitmap;)Z
 *     0000: iget-object v0, v5, L<obf>;-><obf>:Landroid/content/Context;
 *     0002: invoke-virtual {v0}, Landroid/content/Context;->getPackageManager()...
 *     0006: invoke-virtual {v6, v0}, Landroid/content/Intent;->resolveActivity(...)
 *     000b: if-eqz v0, :00ab                     # no handler -> cancel
 *     0020: const-string v2, "photos_review_launch_timestamp"
 *     0029: const-string v0, "shared_element_return_transition"
 *     0088: invoke-virtual {v5, v6, v1, v7}, Landroid/app/Activity;->startActivityForResult(...)
 *     ...
 *     00bd: const-string v6, "Photos is disabled."   # thrown when resolveActivity == null
 * .end method
 * ```
 *
 * All three call sites that build a review intent
 * (thumbnail tap, filmstrip transition end, and the "open gallery" shortcut)
 * converge here, so a single injection at instruction 0 covers every path.
 *
 * The method's own `resolveActivity(...) == null` guard and the `try/catch`
 * around `startActivityForResult` are deliberately left intact - after the
 * redirect they become the graceful "no compatible activity installed" and
 * "target activity threw during launch" handling.
 */
internal object ThumbnailReviewLauncherFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf(
        "Landroid/content/Intent;",
        "Landroid/view/View;",
        "Landroid/graphics/Bitmap;",
    ),
    filters = listOf(
        methodCall(definingClass = "Landroid/content/Intent;", name = "resolveActivity"),
        string("photos_review_launch_timestamp"),
        string("shared_element_return_transition"),
        methodCall(definingClass = "Landroid/app/Activity;", name = "startActivityForResult"),
    ),
)

/**
 * The Google Photos availability gate, run before the review transition starts.
 *
 * This is the older code shape, in which the gate calls `PackageManager`
 * directly. In 10.4.117.936816638.14 this is:
 *
 * ```
 * .method public final b(Lj$/util/Optional;)V
 *     0000: const-string v0, "com.google.android.apps.photos"
 *     0010: invoke-virtual {v2}, L<obf>;->a()Landroid/content/pm/PackageInfo;
 *     001a: if-nez v3, :0059                  # null  -> "install Photos" dialog
 *     005f: invoke-virtual {v2, v0}, Landroid/content/pm/PackageManager;->getApplicationEnabledSetting(...)I
 *     0066: if-ne v2, v3, :01d7               # not enabled -> "Photos is disabled" dialog
 *     0070: invoke-virtual {v2, v0}, Landroid/content/pm/PackageManager;->isPackageSuspended(...)Z
 *     0074: if-eqz v0, :00aa                  # suspended -> bounce to Photos launcher
 *     01e5: const-string v0, "Photos is disabled. Canceling."
 * .end method
 * ```
 *
 * This is the code that produces the prompt asking the user to re-enable Google
 * Photos. The three probes are replaced with extension stand-ins of identical
 * shape; everything else in the method - transition setup, filmstrip lookup,
 * bitmap handoff - is untouched.
 *
 * Newer releases moved the two `PackageManager` probes behind a wrapper class;
 * use [PhotosGateHelperFingerprint] for those. Both shapes are resolved before
 * anything is mutated, and exactly one must match.
 *
 * The parameter is declared as the bare object type `"L"` rather than
 * `Lj$/util/Optional;` because core-library-desugaring prefixes are a build
 * detail that may change between releases.
 */
internal object PhotosAvailabilityGateFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(
        // [0] the only literal reference to the Photos package in this method
        string(PHOTOS_PACKAGE_NAME),
        // [1] the wrapper returning Photos' PackageInfo (null when unavailable)
        methodCall(returnType = "Landroid/content/pm/PackageInfo;"),
        // [2] enabled-state probe
        methodCall(
            definingClass = "Landroid/content/pm/PackageManager;",
            name = "getApplicationEnabledSetting",
        ),
        // [3] suspended-state probe
        methodCall(
            definingClass = "Landroid/content/pm/PackageManager;",
            name = "isPackageSuspended",
        ),
        // [4] the log line emitted immediately before the "Photos is disabled" dialog
        string("Photos is disabled. Canceling."),
    ),
)

/**
 * The Google Photos availability gate as refactored in newer releases.
 *
 * In 11.1.040.982810059.19 the `PackageManager` probes now live on a small
 * wrapper class, so the gate no longer names the Photos package or calls
 * `PackageManager` itself:
 *
 * ```
 * .method public final b(Lj$/util/Optional;)V
 *     0003: invoke-virtual {v7}, L<gate>;->c()Z
 *     000c: invoke-virtual {v0}, L<helper>;->a()Landroid/content/pm/PackageInfo;
 *     0018: if-nez v1, :0056                # null -> "cannot find" dialog
 *     0028: const-string v0, "Cannot find Photos package info. Canceling."
 *     0056: invoke-virtual {v0}, L<helper>;->c()Z     # enabled probe
 *     006b: const-string v0, "Photos is disabled. Canceling."
 *     0099: invoke-virtual {v0}, L<helper>;->d()Z     # suspended probe
 *     00ad: const-string v0, "Photos is suspended. Canceling."
 *     ...
 *     02e3: invoke-virtual {v0, v1, v2, v3}, L<gate>;->e(Intent,View,Bitmap)Z
 * .end method
 * ```
 *
 * The wrapper probes take no parameters and return boolean, so each is a
 * single-register call. The patch replaces the three wrapper calls inside the
 * gate itself; the wrapper class is left untouched because unrelated
 * capability checks (for example `Lldp;->af()Z`) also use it.
 *
 * Filter order follows the instruction order in the release above: the
 * PackageInfo call, then the enabled probe, then the disabled log line, then
 * the suspended probe, then the suspended log line.
 */
internal object PhotosGateHelperFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(
        // [0] wrapper returning Photos' PackageInfo (null when unavailable)
        methodCall(returnType = "Landroid/content/pm/PackageInfo;"),
        // [1] enabled-state wrapper, zero-argument boolean call
        methodCall(parameters = emptyList(), returnType = "Z"),
        // [2] log line emitted by the "Photos is disabled" branch
        string("Photos is disabled. Canceling."),
        // [3] suspended-state wrapper, zero-argument boolean call
        methodCall(parameters = emptyList(), returnType = "Z"),
        // [4] log line emitted by the "Photos is suspended" branch
        string("Photos is suspended. Canceling."),
    ),
)

/** Index into [PhotosAvailabilityGateFingerprint]'s filters. */
internal const val GATE_PACKAGE_INFO_FILTER = 1

/** Index into [PhotosAvailabilityGateFingerprint]'s filters. */
internal const val GATE_ENABLED_SETTING_FILTER = 2

/** Index into [PhotosAvailabilityGateFingerprint]'s filters. */
internal const val GATE_SUSPENDED_FILTER = 3

/** Index into [PhotosGateHelperFingerprint]'s filters. */
internal const val HELPER_GATE_PACKAGE_INFO_FILTER = 0

/** Index into [PhotosGateHelperFingerprint]'s filters. */
internal const val HELPER_GATE_ENABLED_FILTER = 1

/** Index into [PhotosGateHelperFingerprint]'s filters. */
internal const val HELPER_GATE_SUSPENDED_FILTER = 3
