package com.crabaret.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** The app from the Play Store is updated by the Play Store. This stands in for the other Updates.kt, in `src/open`. */
object Updates {
    val word get() = ""
    val note: String? get() = null
    fun begin(c: Context) {}
    fun start() {}
    fun close() {}
    @Composable
    fun Box() { val c = LocalContext.current; Button("Open the Play Store", Modifier.broad(), main = false) { try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${c.packageName}"))) } catch (_: ActivityNotFoundException) { browse(c, "https://play.google.com/store/apps/details?id=${c.packageName}") } } }
    @Composable
    fun Switch() {}
    @Composable
    fun Now() = Box()
}
