package dev.m4btool

/** Native m4b-tool engine wrapper. Package/class names must match the JNI symbol table. */
object M4bTool {
    val isLoaded: Boolean = try {
        System.loadLibrary("m4b_tool_jni")
        true
    } catch (t: Throwable) {
        false
    }

    @JvmStatic external fun inspect(path: String): String
    @JvmStatic external fun fix(input: String, output: String): String
    @JvmStatic external fun extractCover(input: String, output: String): String
}