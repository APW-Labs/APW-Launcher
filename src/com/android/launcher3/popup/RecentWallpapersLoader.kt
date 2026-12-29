/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.popup

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.android.launcher3.util.Executors
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Loads real recent wallpaper thumbnails for the workspace long-press popup.
 *
 * Priority:
 * 1. AOSP/Pixel `RecentWallpapersProvider` (`list_recent`) when accessible (e.g. system/ROM build).
 * 2. Real current wallpaper via `WallpaperManager.getDrawable()` cached locally into a rolling
 *    4-item thumbnail history (requires runtime/system permission; silently returns empty if
 *    blocked by `SecurityException` on Android 13+ non-system installs).
 *
 * Never synthesizes fake flat-color placeholder tiles.
 */
object RecentWallpapersLoader {
    private const val TAG = "RecentWallpapersLoader"
    private const val MAX_ITEMS = 4
    private const val MAX_THUMB_WIDTH = 280
    private const val CACHE_DIR_NAME = "recent_wallpapers"

    private val PROVIDER_AUTHORITIES =
        listOf(
            "com.google.android.apps.wallpaper.provider.RecentWallpapersProvider",
            "com.android.wallpaper.provider.RecentWallpapersProvider",
        )

    private val mainHandler = Handler(Looper.getMainLooper())

    data class RecentWallpaperItem(
        val id: String?,
        val bitmap: Bitmap,
        val isActive: Boolean,
        val providerAuthority: String? = null,
    )

    fun loadAsync(context: Context, onLoaded: (List<RecentWallpaperItem>) -> Unit) {
        val appContext = context.applicationContext
        Executors.UI_HELPER_EXECUTOR.execute {
            val items = loadFromProvider(appContext).ifEmpty { loadFromWallpaperManager(appContext) }
            if (items.isNotEmpty()) {
                mainHandler.post { onLoaded(items) }
            }
        }
    }

    /** Attempts to ask `RecentWallpapersProvider` to apply a selected wallpaper. */
    fun tryApplyRecentWallpaper(context: Context, item: RecentWallpaperItem): Boolean {
        val id = item.id ?: return false
        val authority = item.providerAuthority ?: return false
        return runCatching {
                val uri = Uri.parse("content://$authority/set_recent_wallpaper")
                val values = ContentValues().apply { put("id", id) }
                context.contentResolver.update(uri, values, null, null) > 0
            }
            .getOrDefault(false)
    }

    private fun loadFromProvider(context: Context): List<RecentWallpaperItem> {
        val resolver = context.contentResolver
        for (authority in PROVIDER_AUTHORITIES) {
            val listUri = Uri.parse("content://$authority/list_recent")
            val result =
                runCatching {
                        val items = mutableListOf<RecentWallpaperItem>()
                        resolver.query(listUri, null, null, null, null)?.use { cursor ->
                            val idCol = cursor.getColumnIndex("id")
                            val thumbCol = cursor.getColumnIndex("thumb_uri")
                            var index = 0
                            while (cursor.moveToNext() && items.size < MAX_ITEMS) {
                                val id = if (idCol >= 0) cursor.getString(idCol) else null
                                val thumbUriStr =
                                    if (thumbCol >= 0) cursor.getString(thumbCol) else null
                                val bmp =
                                    loadProviderBitmap(
                                        context = context,
                                        authority = authority,
                                        id = id,
                                        thumbUriStr = thumbUriStr,
                                        isActive = index == 0,
                                    )
                                if (bmp != null) {
                                    items.add(
                                        RecentWallpaperItem(
                                            id = id,
                                            bitmap = bmp,
                                            isActive = index == 0,
                                            providerAuthority = authority,
                                        )
                                    )
                                }
                                index++
                            }
                        }
                        items
                    }
                    .onFailure { Log.d(TAG, "Provider $authority unavailable: ${it.message}") }
                    .getOrNull()
            if (!result.isNullOrEmpty()) return result
        }
        return emptyList()
    }

    private fun loadProviderBitmap(
        context: Context,
        authority: String,
        id: String?,
        thumbUriStr: String?,
        isActive: Boolean,
    ): Bitmap? {
        val candidateUris = buildList {
            if (!thumbUriStr.isNullOrEmpty()) add(Uri.parse(thumbUriStr))
            if (!id.isNullOrEmpty()) {
                add(Uri.parse("content://$authority/thumb/$id"))
                add(Uri.parse("content://$authority/wallpaper/$id"))
            }
        }
        for (uri in candidateUris) {
            val bmp =
                runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    }
                    .getOrNull()
            if (bmp != null) return scaleDown(bmp)
        }
        if (isActive) {
            return readCurrentWallpaperBitmap(context)
        }
        return null
    }

    private fun loadFromWallpaperManager(context: Context): List<RecentWallpaperItem> {
        val cacheDir = File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
        val currentBmp = readCurrentWallpaperBitmap(context)
        if (currentBmp != null) {
            cacheWallpaperThumbnail(cacheDir, currentBmp)
        }
        val cachedFiles =
            cacheDir
                .listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(MAX_ITEMS)
                .orEmpty()

        return cachedFiles.mapIndexedNotNull { idx, file ->
            val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            bmp?.let { RecentWallpaperItem(id = file.name, bitmap = it, isActive = idx == 0) }
        }
    }

    private fun readCurrentWallpaperBitmap(context: Context): Bitmap? {
        return runCatching {
                val wm = WallpaperManager.getInstance(context)
                val drawable: Drawable = wm.peekDrawable() ?: wm.drawable ?: return@runCatching null
                drawableToThumbnail(drawable)
            }
            .onFailure { Log.d(TAG, "Cannot read current wallpaper: ${it.message}") }
            .getOrNull()
    }

    private fun drawableToThumbnail(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return scaleDown(drawable.bitmap)
        }
        val rawW = drawable.intrinsicWidth.takeIf { it > 0 } ?: MAX_THUMB_WIDTH
        val rawH = drawable.intrinsicHeight.takeIf { it > 0 } ?: (MAX_THUMB_WIDTH * 16 / 9)
        val scale = min(1f, MAX_THUMB_WIDTH.toFloat() / rawW.toFloat())
        val w = (rawW * scale).roundToInt().coerceAtLeast(1)
        val h = (rawH * scale).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bmp
    }

    private fun scaleDown(src: Bitmap): Bitmap {
        if (src.width <= MAX_THUMB_WIDTH) return src
        val scale = MAX_THUMB_WIDTH.toFloat() / src.width.toFloat()
        val targetW = MAX_THUMB_WIDTH
        val targetH = (src.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, targetW, targetH, true)
    }

    private fun cacheWallpaperThumbnail(cacheDir: File, bitmap: Bitmap) {
        val hash = computeBitmapHash(bitmap)
        val targetFile = File(cacheDir, "$hash.jpg")
        if (targetFile.exists()) {
            targetFile.setLastModified(System.currentTimeMillis())
        } else {
            runCatching {
                FileOutputStream(targetFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
            }
        }
        // Keep only the most recent MAX_ITEMS cached thumbnails.
        cacheDir
            .listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_ITEMS)
            ?.forEach { it.delete() }
    }

    private fun computeBitmapHash(bitmap: Bitmap): String {
        val tiny = Bitmap.createScaledBitmap(bitmap, 16, 16, false)
        val pixels = IntArray(16 * 16)
        tiny.getPixels(pixels, 0, 16, 0, 0, 16, 16)
        if (tiny !== bitmap) tiny.recycle()
        val md = MessageDigest.getInstance("SHA-1")
        pixels.forEach { p ->
            md.update((p shr 24).toByte())
            md.update((p shr 16).toByte())
            md.update((p shr 8).toByte())
            md.update(p.toByte())
        }
        return md.digest().take(8).joinToString("") { "%02x".format(it) }
    }
}
