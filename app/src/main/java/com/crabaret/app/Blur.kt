package com.crabaret.app

import android.graphics.Bitmap
import android.util.LruCache
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt

/* BlurHash (github.com/woltapp/blurhash): a picture in a few dozen letters, which the server sends with each item,
   so that something like the picture is there before the picture is. Each letter is a digit of base 83:
   1 digit: how many colour waves go across and down
   1 digit: how strong the strongest wave is
   4 digits: the average colour
   2 digits for each further wave: how much red, green and blue it adds or takes away */

private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#\$%*+,-.:;=?@[]^_{|}~"

// Waves are added up in linear light; the screen wants sRGB
private fun linear(c: Int): Double { val v = c / 255.0; return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
private fun srgb(v: Double): Int { val x = v.coerceIn(0.0, 1.0); return ((if (x <= 0.0031308) x * 12.92 else 1.055 * x.pow(1 / 2.4) - 0.055) * 255 + 0.5).toInt() }
/** A digit from 0 to 18 for a part of a wave: 9 is nothing, and small values are told more finely */
private fun part(q: Int, largest: Double): Double { val x = (q - 9) / 9.0; return x * abs(x) * largest }

/** The placeholder as [w] × [h] pixels (ARGB), or null when [hash] is not a BlurHash. Free of Android, so that it is tested on the computer. */
fun blurPixels(hash: String, w: Int, h: Int): IntArray? {
    if (hash.length < 6 || w < 1 || h < 1) return null
    val d = IntArray(hash.length) { DIGITS.indexOf(hash[it]) }
    // Up to 9 waves each way: the first digit goes no higher than 80
    if (d.any { it < 0 } || d[0] > 80) return null
    val across = d[0] % 9 + 1; val down = d[0] / 9 + 1; val waves = across * down
    if (d.size != 4 + 2 * waves) return null
    val average = ((d[2] * 83 + d[3]) * 83 + d[4]) * 83 + d[5]
    if (average > 0xFFFFFF) return null
    val largest = (d[1] + 1) / 166.0
    // Red, green and blue of each wave
    val of = DoubleArray(waves * 3)
    of[0] = linear(average shr 16); of[1] = linear(average shr 8 and 255); of[2] = linear(average and 255)
    for (n in 1 until waves) { val v = d[4 + 2 * n] * 83 + d[5 + 2 * n]; of[3 * n] = part(v / 361, largest); of[3 * n + 1] = part(v / 19 % 19, largest); of[3 * n + 2] = part(v % 19, largest) }
    // Worked out once for each column and row, not for each pixel
    val wx = DoubleArray(w * across) { cos(PI * (it / across) * (it % across) / w) }
    val wy = DoubleArray(h * down) { cos(PI * (it / down) * (it % down) / h) }
    return IntArray(w * h) { p ->
        val x = p % w; val y = p / w
        var r = 0.0; var g = 0.0; var b = 0.0
        for (j in 0 until down) for (i in 0 until across) { val s = wx[x * across + i] * wy[y * down + j]; val n = 3 * (j * across + i); r += of[n] * s; g += of[n + 1] * s; b += of[n + 2] * s }
        (0xFF shl 24) or (srgb(r) shl 16) or (srgb(g) shl 8) or srgb(b)
    }
}

/** The size a placeholder is worked out in: the shape of its picture ([shape] is width by height), 32 pixels on the longer side. The screen stretches it. */
fun blurSize(shape: Float): Pair<Int, Int> = if (shape >= 1) 32 to (32 / shape).roundToInt().coerceAtLeast(1) else (32 * shape).roundToInt().coerceAtLeast(1) to 32

/** The placeholders worked out so far */
object Blurs {
    private val memory = LruCache<String, Bitmap>(500)
    private fun key(hash: String, size: Pair<Int, Int>) = "${size.first}x${size.second} $hash"
    fun ready(art: Art): Bitmap? = art.blur?.let { memory.get(key(it, blurSize(art.shape))) }
    fun make(art: Art): Bitmap? {
        val hash = art.blur ?: return null; val size = blurSize(art.shape); val (w, h) = size
        val pixels = blurPixels(hash, w, h) ?: return null
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).also { memory.put(key(hash, size), it) }
    }
}
