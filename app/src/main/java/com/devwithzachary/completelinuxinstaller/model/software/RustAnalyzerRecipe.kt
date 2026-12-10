package com.devwithzachary.completelinuxinstaller.model.software

import com.devwithzachary.completelinuxinstaller.model.PackageManagerType
import com.devwithzachary.completelinuxinstaller.model.SoftwareCategory

val RustAnalyzerRecipe = SoftwareRecipe(
    id = "rust_analyzer",
    name = "Rust Analyzer",
    description = "Language server for Rust: completion and live errors in the built-in editor",
    category = SoftwareCategory.DEVELOPMENT,
    iconName = "Code",
    expectedBinaries = listOf("usr/bin/rust-analyzer"),
    packagesByManager = mapOf(
        PackageManagerType.APT to listOf("rust-analyzer", "rust-src"),
        PackageManagerType.DNF to listOf("rust-analyzer", "rust-src"),
        PackageManagerType.APK to listOf("rust-analyzer", "rust-src"),
        PackageManagerType.PACMAN to listOf("rust-analyzer", "rust-src"),
        PackageManagerType.XBPS to listOf("rust-analyzer", "rust-src")
    ),
    postInstallNotes = "Turn on the language server from the editor menu while a .rs file is open."
)
