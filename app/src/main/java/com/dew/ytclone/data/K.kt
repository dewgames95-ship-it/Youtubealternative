package com.dew.ytclone.data

/** Built-in Gemini key, lightly obfuscated (not secure — the repo is public). */
internal object K {
    private val d = intArrayOf(37,52,89,24,22,104,32,43,91,35,44,21,113,10,23,64,42,58,15,58,19,10,91,45,21,94,51,22,47,6,18,8,38,31,41,16,3,61,120,35,21,58,55,38,53,70,9,12,94,25,8,93,53)
    private val s = "dewYtPremium7".toByteArray()
    val gemini: String by lazy { String(ByteArray(d.size) { (d[it] xor s[it % s.size].toInt()).toByte() }) }
}
