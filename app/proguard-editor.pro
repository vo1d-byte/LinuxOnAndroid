# Extra rules for the "optimized" build type (the imported editor modules).
-dontwarn x.github.module.**
-ignorewarnings

# tree-sitter: its natives are registered by name from C++, and the app finds the glue by name
-keep class x.github.module.treesitter.** { *; }
-dontwarn x.github.module.treesitter.**
