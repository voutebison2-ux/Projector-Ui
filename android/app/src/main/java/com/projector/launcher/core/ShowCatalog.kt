package com.projector.launcher.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader

data class ShowCardItem(
    val id: String,
    val rank: Int,
    val title: String,
    val query: String,
    val meta: String,
    val targetAppHints: List<String>,
    val colorTop: Int,
    val colorBottom: Int,
    val accent: Int,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val recTitle: com.projector.launcher.core.recs.Title? = null
)

/**
 * Curated series list whose portrait poster covers and wide ("long") background covers
 * are fetched live on-demand by [com.projector.launcher.core.media.SeriesArtworkService]
 * (zero pre-downloaded artwork bundled in the APK).
 */
object ShowCatalog {

    val items: List<ShowCardItem> = listOf(
        ShowCardItem(
            id = "series_suits",
            rank = 1,
            title = "Suits",
            query = "Suits",
            meta = "Drama · Legal",
            targetAppHints = listOf("netflix", "prime", "peacock"),
            colorTop = Color.rgb(22, 34, 52),
            colorBottom = Color.rgb(8, 12, 20),
            accent = Color.rgb(147, 197, 253)
        ),
        ShowCardItem(
            id = "series_breaking_bad",
            rank = 2,
            title = "Breaking Bad",
            query = "Breaking Bad",
            meta = "Crime · Drama",
            targetAppHints = listOf("netflix"),
            colorTop = Color.rgb(24, 62, 42),
            colorBottom = Color.rgb(10, 18, 14),
            accent = Color.rgb(110, 231, 183)
        ),
        ShowCardItem(
            id = "series_aot",
            rank = 3,
            title = "Attack on Titan",
            query = "Attack on Titan",
            meta = "Anime · Action",
            targetAppHints = listOf("crunchyroll", "netflix", "disney"),
            colorTop = Color.rgb(92, 42, 30),
            colorBottom = Color.rgb(18, 10, 12),
            accent = Color.rgb(253, 186, 116)
        ),
        ShowCardItem(
            id = "series_arcane",
            rank = 4,
            title = "Arcane",
            query = "Arcane",
            meta = "Animation · Sci-Fi",
            targetAppHints = listOf("netflix"),
            colorTop = Color.rgb(68, 34, 98),
            colorBottom = Color.rgb(12, 10, 24),
            accent = Color.rgb(192, 132, 252)
        ),
        ShowCardItem(
            id = "series_got",
            rank = 5,
            title = "Game of Thrones",
            query = "Game of Thrones",
            meta = "Fantasy · Drama",
            targetAppHints = listOf("max", "hbo", "prime"),
            colorTop = Color.rgb(48, 56, 72),
            colorBottom = Color.rgb(12, 14, 20),
            accent = Color.rgb(226, 232, 240)
        )
    )

    val allItems: List<ShowCardItem> = items + listOf(
        ShowCardItem(
            id = "series_stranger_things",
            rank = 6,
            title = "Stranger Things",
            query = "Stranger Things",
            meta = "Sci-Fi · Mystery",
            targetAppHints = listOf("netflix"),
            colorTop = Color.rgb(86, 22, 28),
            colorBottom = Color.rgb(12, 8, 14),
            accent = Color.rgb(252, 165, 165)
        ),
        ShowCardItem(
            id = "series_last_of_us",
            rank = 7,
            title = "The Last of Us",
            query = "The Last of Us",
            meta = "Drama · Thriller",
            targetAppHints = listOf("max", "hbo", "prime"),
            colorTop = Color.rgb(52, 62, 42),
            colorBottom = Color.rgb(12, 16, 12),
            accent = Color.rgb(190, 242, 100)
        ),
        ShowCardItem(
            id = "series_severance",
            rank = 8,
            title = "Severance",
            query = "Severance",
            meta = "Thriller · Sci-Fi",
            targetAppHints = listOf("apple", "tv"),
            colorTop = Color.rgb(24, 58, 72),
            colorBottom = Color.rgb(8, 16, 22),
            accent = Color.rgb(103, 232, 249)
        ),
        ShowCardItem(
            id = "series_peaky_blinders",
            rank = 9,
            title = "Peaky Blinders",
            query = "Peaky Blinders",
            meta = "Crime · Drama",
            targetAppHints = listOf("netflix"),
            colorTop = Color.rgb(46, 38, 32),
            colorBottom = Color.rgb(14, 12, 12),
            accent = Color.rgb(253, 224, 71)
        ),
        ShowCardItem(
            id = "series_chernobyl",
            rank = 10,
            title = "Chernobyl",
            query = "Chernobyl",
            meta = "History · Drama",
            targetAppHints = listOf("max", "hbo"),
            colorTop = Color.rgb(42, 54, 48),
            colorBottom = Color.rgb(10, 14, 14),
            accent = Color.rgb(134, 239, 172)
        ),
        ShowCardItem(
            id = "series_dark",
            rank = 11,
            title = "Dark",
            query = "Dark",
            meta = "Sci-Fi · Thriller",
            targetAppHints = listOf("netflix"),
            colorTop = Color.rgb(62, 52, 22),
            colorBottom = Color.rgb(10, 10, 12),
            accent = Color.rgb(250, 204, 21)
        ),
        ShowCardItem(
            id = "series_bcs",
            rank = 12,
            title = "Better Call Saul",
            query = "Better Call Saul",
            meta = "Crime · Drama",
            targetAppHints = listOf("netflix"),
            colorTop = Color.rgb(84, 46, 24),
            colorBottom = Color.rgb(16, 12, 10),
            accent = Color.rgb(251, 191, 36)
        )
    )

    fun createPlaceholderBitmap(item: ShowCardItem, width: Int = 240, height: Int = 360): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(item.colorTop, item.colorBottom),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return bmp
    }
}
