package com.devwithzachary.completelinuxinstaller.ui.screens.editor

/** What the lightweight highlighter needs to know about a language. */
class Lang(
    val name: String,
    val keywords: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val lineComments: List<String> = emptyList(),
    val blockStart: String? = null,
    val blockEnd: String? = null,
    val quotes: String = "\"'",
    val tripleQuotes: Boolean = false,
    val backtick: Boolean = false,
    val dollarVars: Boolean = false,
    val annotations: Boolean = false,
    val tagMode: Boolean = false,
    val ignoreCase: Boolean = false,
    val classNames: Boolean = true
) {
    val hasMultiline: Boolean = blockStart != null || tripleQuotes || backtick
}

private fun words(text: String): Set<String> = text.trim().split(Regex("\\s+")).toSet()

object EditorLanguages {

    private val C_STYLE_COMMENTS = listOf("//")

    private val python = Lang(
        "Python",
        keywords = words(
            "and as assert async await break class continue def del elif else except finally for from " +
                "global if import in is lambda nonlocal not or pass raise return try while with yield match case"
        ),
        types = words(
            "True False None self cls int str float bool list dict set tuple bytes object print len range " +
                "type super open isinstance enumerate zip map filter"
        ),
        lineComments = listOf("#"),
        tripleQuotes = true,
        annotations = true
    )

    private val cLike = Lang(
        "C/C++",
        keywords = words(
            "auto break case catch class const constexpr continue default delete do else enum explicit extern " +
                "for friend goto if inline namespace new noexcept operator private protected public register " +
                "return sizeof static struct switch template this throw try typedef typename union using " +
                "virtual volatile while override final nullptr true false"
        ),
        types = words(
            "void int char short long float double unsigned signed bool size_t uint8_t uint16_t uint32_t " +
                "uint64_t int8_t int16_t int32_t int64_t string vector map set NULL std"
        ),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        quotes = "\"'"
    )

    private val java = Lang(
        "Java",
        keywords = words(
            "abstract assert break case catch class continue default do else enum extends final finally for " +
                "if implements import instanceof interface native new package private protected public " +
                "return static strictfp super switch synchronized this throw throws transient try volatile " +
                "while var record sealed permits yield true false null"
        ),
        types = words("void int long short byte float double boolean char String Object List Map Set Integer Long"),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        annotations = true
    )

    private val kotlin = Lang(
        "Kotlin",
        keywords = words(
            "abstract annotation as break by catch class companion const constructor continue crossinline data " +
                "do else enum expect external false final finally for fun get if import in infix init inline " +
                "inner interface internal is lateinit noinline null object open operator out override package " +
                "private protected public reified return sealed set super suspend this throw true try typealias " +
                "val var vararg when where while"
        ),
        types = words("Int Long Short Byte Float Double Boolean Char String Unit Any Nothing List Map Set Array"),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        annotations = true
    )

    private val javascript = Lang(
        "JavaScript",
        keywords = words(
            "async await break case catch class const continue debugger default delete do else export extends " +
                "finally for from function if import in instanceof let new of return static super switch this " +
                "throw try typeof var void while with yield true false null undefined"
        ),
        types = words("Array Object String Number Boolean Promise Map Set Date JSON Math console window document"),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        backtick = true
    )

    private val typescript = Lang(
        "TypeScript",
        keywords = javascript.keywords + words(
            "abstract as declare enum implements interface keyof namespace private protected public readonly " +
                "type unknown never any"
        ),
        types = javascript.types + words("string number boolean void"),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        backtick = true,
        annotations = true
    )

    private val rust = Lang(
        "Rust",
        keywords = words(
            "as async await break const continue crate dyn else enum extern false fn for if impl in let loop " +
                "match mod move mut pub ref return self Self static struct super trait true type unsafe use " +
                "where while"
        ),
        types = words(
            "i8 i16 i32 i64 i128 isize u8 u16 u32 u64 u128 usize f32 f64 bool char str String Vec Option " +
                "Result Some None Ok Err Box"
        ),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        quotes = "\""
    )

    private val go = Lang(
        "Go",
        keywords = words(
            "break case chan const continue default defer else fallthrough for func go goto if import " +
                "interface map package range return select struct switch type var true false nil iota"
        ),
        types = words(
            "int int8 int16 int32 int64 uint uint8 uint16 uint32 uint64 float32 float64 string bool byte " +
                "rune error any"
        ),
        lineComments = C_STYLE_COMMENTS,
        blockStart = "/*", blockEnd = "*/",
        quotes = "\"'",
        backtick = true
    )

    private val shell = Lang(
        "Shell",
        keywords = words(
            "if then else elif fi for while until do done case esac in function select time return exit " +
                "break continue local export readonly declare unset source alias echo cd set shift trap eval exec"
        ),
        lineComments = listOf("#"),
        dollarVars = true,
        classNames = false
    )

    private val json = Lang(
        "JSON",
        keywords = words("true false null"),
        quotes = "\"",
        classNames = false
    )

    private val yaml = Lang(
        "YAML",
        keywords = words("true false null yes no on off"),
        lineComments = listOf("#"),
        classNames = false
    )

    private val toml = Lang(
        "TOML/INI",
        keywords = words("true false"),
        lineComments = listOf("#", ";"),
        classNames = false
    )

    private val html = Lang(
        "HTML/XML",
        lineComments = emptyList(),
        blockStart = "<!--", blockEnd = "-->",
        tagMode = true,
        classNames = false
    )

    private val css = Lang(
        "CSS",
        keywords = words("important"),
        blockStart = "/*", blockEnd = "*/",
        classNames = false
    )

    private val sql = Lang(
        "SQL",
        keywords = words(
            "select from where and or not insert into values update set delete create table drop alter " +
                "index join left right inner outer on group by order having limit offset as distinct union " +
                "primary key foreign references null is in like between case when then else end"
        ),
        types = words("int integer text varchar char boolean date timestamp float double"),
        lineComments = listOf("--"),
        blockStart = "/*", blockEnd = "*/",
        ignoreCase = true,
        classNames = false
    )

    private val lua = Lang(
        "Lua",
        keywords = words(
            "and break do else elseif end false for function goto if in local nil not or repeat return then " +
                "true until while"
        ),
        lineComments = listOf("--"),
        classNames = false
    )

    private val php = Lang(
        "PHP",
        keywords = words(
            "abstract and array as break case catch class clone const continue declare default do echo else " +
                "elseif empty extends final finally fn for foreach function global if implements include " +
                "instanceof interface isset namespace new or print private protected public require return " +
                "static switch throw trait try use var while yield true false null"
        ),
        lineComments = listOf("//", "#"),
        blockStart = "/*", blockEnd = "*/",
        dollarVars = true
    )

    private val ruby = Lang(
        "Ruby",
        keywords = words(
            "alias and begin break case class def defined do else elsif end ensure false for if in module " +
                "next nil not or redo rescue retry return self super then true undef unless until when while yield"
        ),
        lineComments = listOf("#")
    )

    private val makefile = Lang(
        "Makefile",
        keywords = words("ifeq ifneq ifdef ifndef else endif include define endef"),
        lineComments = listOf("#"),
        dollarVars = true,
        classNames = false
    )

    /** The language for a file name, or null for plain text. */
    fun forFile(fileName: String): Lang? {
        val lower = fileName.lowercase()
        if (lower == "makefile" || lower == "gnumakefile") return makefile
        if (lower == "dockerfile" || lower == ".bashrc" || lower == ".profile" || lower == ".zshrc") return shell
        return when (lower.substringAfterLast('.', "")) {
            "py", "pyw" -> python
            "c", "h", "cc", "cpp", "cxx", "hpp", "hh", "hxx", "ino" -> cLike
            "java" -> java
            "kt", "kts" -> kotlin
            "js", "mjs", "cjs", "jsx" -> javascript
            "ts", "tsx" -> typescript
            "rs" -> rust
            "go" -> go
            "sh", "bash", "zsh", "fish", "env" -> shell
            "json", "jsonc" -> json
            "yml", "yaml" -> yaml
            "toml", "ini", "cfg", "conf", "properties" -> toml
            "html", "htm", "xml", "svg", "xhtml", "vue" -> html
            "css", "scss", "less" -> css
            "sql" -> sql
            "lua" -> lua
            "php" -> php
            "rb" -> ruby
            else -> null
        }
    }
}
