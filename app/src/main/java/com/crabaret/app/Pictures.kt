package com.crabaret.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Loads posters and scenery. Servers may send the original file, so pictures are made smaller here before they take up memory. */
object Pictures {
    /** How often a picture's last use is written down: not at each look, as a list that is scrolled looks all the time */
    private const val STAMP = 3_600_000L
    private lateinit var dir: File
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) { override fun sizeOf(k: String, v: Bitmap) = v.allocationByteCount }
    private val few = Semaphore(4)
    /** When each picture's use was last written down */
    private val stamped = ConcurrentHashMap<String, Long>()
    /** The bytes on the disk, so that it is known when the limit is passed without looking at every file */
    private val bytes = AtomicLong()
    private val limit get() = Device.pictures * 1_000_000L

    fun begin(c: Context) { dir = File(c.cacheDir, "pictures").apply { mkdirs() }; trim() }
    /** Deletes what was not used for 30 days, and what does not fit */
    fun trim() { always.launch { tidy() } }
    @Synchronized fun tidy() {
        val now = System.currentTimeMillis()
        // A half fetched picture that is this old was left by an app that was closed meanwhile
        val (parts, whole) = dir.listFiles().orEmpty().partition { it.name.endsWith(".part") }
        parts.filter { now - it.lastModified() > STAMP }.forEach { it.delete() }
        val all = whole.map { Stored(it.name, it.length(), it.lastModified()) }
        // Over the limit, a tenth is made free, or each further picture would have every file looked at again
        val room = if (all.sumOf { it.size } > limit) limit / 10 * 9 else limit
        val gone = evict(all, room, now).filter { File(dir, it).delete() }.toSet()
        bytes.set(all.filter { it.name !in gone }.sumOf { it.size })
    }
    /** How many bytes the pictures take */
    fun used(): Long = dir.listFiles().orEmpty().sumOf { it.length() }
    fun clear() { dir.listFiles().orEmpty().filterNot { it.name.endsWith(".part") }.forEach { it.delete() }; stamped.clear(); memory.evictAll(); bytes.set(0) }
    /** Raised at each sign-out: a picture that was on its way then is not kept */
    @Volatile private var turn = 0
    /** Signed out: the pictures go too, so that the next person does not start with the last one's on the phone */
    fun drop() { turn++; if (::dir.isInitialized) always.launch { clear() } }
    // Sizes go in steps, so that nearly equal places share a picture
    private fun step(w: Int) = when { w <= 200 -> 200; w <= 400 -> 400; w <= 720 -> 720; else -> 1280 }
    private fun key(path: String, w: Int) = "${if (away(path)) "" else Server.address}$path@${step(w)}"
    /** Some servers name the pictures of another site. That site must not get the sign-in. */
    private fun away(path: String) = path.startsWith("http://") || path.startsWith("https://")
    fun ready(path: String, w: Int): Bitmap? { val k = key(path, w); return memory.get(k)?.also { if (stale(k)) always.launch { file(k).setLastModified(System.currentTimeMillis()) } } }
    private fun file(key: String) = File(dir, MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) })
    /** Whether the use of this picture is to be written down now; says yes once an hour */
    private fun stale(key: String): Boolean { val now = System.currentTimeMillis(); if (now - (stamped[key] ?: 0) < STAMP) return false; stamped[key] = now; return true }

    suspend fun load(path: String, w: Int): Bitmap? = ready(path, w) ?: withContext(Dispatchers.IO) { few.withPermit {
        ready(path, w) ?: try {
            val k = key(path, w); val f = file(k); val t = turn
            if (!f.exists()) { fetch(if (away(path)) path else "${Server.address}$path${if ('?' in path) '&' else '?'}maxWidth=${step(w)}&quality=90", f, !away(path)); stamped[k] = System.currentTimeMillis(); if (bytes.addAndGet(f.length()) > limit) trim() }
            // From the memory it may be gone while the file stays: the file's own time counts
            else if (System.currentTimeMillis() - f.lastModified() > STAMP) { f.setLastModified(System.currentTimeMillis()); stamped[k] = System.currentTimeMillis() }
            if (t != turn) { f.delete(); return@withPermit null }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var s = 1; while (o.outWidth / (s * 2) >= step(w)) s *= 2
            val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
            if (b == null) f.delete() else memory.put(key(path, w), b)
            b
        } catch (_: IOException) { null }
    } }
    private fun fetch(url: String, to: File, ours: Boolean) {
        val c = URL(url).openConnection() as HttpURLConnection
        // Android may have emptied the cache meanwhile
        dir.mkdirs()
        val part = File.createTempFile("picture", ".part", dir)
        try {
            c.connectTimeout = 8000; c.readTimeout = 20_000; if (ours) c.setRequestProperty("Authorization", Server.header())
            if (c.responseCode != 200) throw IOException("picture ${c.responseCode}")
            c.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }
            part.renameTo(to)
        } finally { c.disconnect(); part.delete() }
    }
}

/** A picture that is not an item's: there is nothing to show before it */
@Composable
fun Picture(path: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, align: Alignment = Alignment.Center, words: String? = null, none: @Composable () -> Unit = {}) =
    Picture(path?.let { Art(it) }, modifier, scale, align, words, none)

/** The picture fades in over its placeholder, which is there at once. A picture still in memory is simply there. */
@Composable
fun Picture(art: Art?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, align: Alignment = Alignment.Center, words: String? = null, none: @Composable () -> Unit = {}) {
    val path = art?.path
    var width by remember { mutableIntStateOf(0) }
    var bitmap by remember(path) { mutableStateOf<Bitmap?>(null) }
    var blur by remember(path) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(path) { mutableStateOf(path == null) }
    val show = remember(path) { Animatable(0f) }
    LaunchedEffect(path, width) {
        if (art == null || path == null || width == 0) return@LaunchedEffect
        val at = Pictures.ready(path, width)
        if (at != null) { bitmap = at; show.snapTo(1f); blur = null; return@LaunchedEffect }
        // Before the loading, where it might wait for other pictures
        if (bitmap == null && art.blur != null) blur = Blurs.ready(art) ?: withContext(Dispatchers.Default) { Blurs.make(art) }
        val b = Pictures.load(path, width)
        if (b == null) failed = true else { bitmap = b; show.animateTo(1f, tween(240)); blur = null }
    }
    Box(modifier.onSizeChanged { width = it.width }, propagateMinConstraints = true) {
        val b = bitmap; val under = blur
        // Gone once the picture has faded in, and when it cannot be loaded: then the fallback stands alone
        if (under != null && (b != null || !failed)) Image(remember(under) { under.asImageBitmap() }, null, Modifier, align, scale)
        if (b != null) Image(remember(b) { b.asImageBitmap() }, words, Modifier.graphicsLayer { alpha = show.value }, align, scale)
        else if (failed) Box(contentAlignment = Alignment.Center) { none() }
    }
}
