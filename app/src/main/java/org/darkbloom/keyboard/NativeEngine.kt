package org.darkbloom.keyboard

object NativeEngine {
    init { try { System.loadLibrary("darkbloom_core") } catch (_: UnsatisfiedLinkError) { } }
    external fun suggest(context: String, prefix: String): Array<String>
    external fun correct(word: String): String
    external fun transliterate(text: String, target: String): String
    external fun swipe(trace: String): String?
}
