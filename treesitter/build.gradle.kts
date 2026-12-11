import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
}

android {
    namespace = "x.github.module.treesitter"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")

        externalNativeBuild {
            cmake {
                arguments("-DANDROID_STL=c++_static")
                abiFilters("arm64-v8a")
                cFlags("-fcolor-diagnostics")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// The tree-sitter C sources are cloned (a fixed tag) into src/main/cpp/tree-sitter before the build.
val treeSitterBranch = providers.gradleProperty("treeSitterBranch").orElse("v0.27.1")
val python = providers.gradleProperty("python").orElse("python3")
val clone = tasks.register<Exec>("clone") {
    group = "build setup"
    description = "Clones the tree-sitter sources into src/main/cpp/tree-sitter"
    workingDir(projectDir)
    commandLine(
        python.get(),
        file("get_treesitter_source.py").absolutePath,
        "--branch", treeSitterBranch.get()
    )
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(clone) }

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    // the glue (highlighter) is written against the editor's SyntaxHighlighter
    implementation(project(":editor"))
    implementation("org.jetbrains.kotlin:kotlin-reflect:2.3.20")
}
