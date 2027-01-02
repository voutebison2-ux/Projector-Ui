package com.projector.launcher.core

import com.projector.launcher.R

data class BuiltinAppSpec(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val iconRes: Int,
    val brandColor: Int
)

/**
 * First-class built-in PIC apps shown directly inside the Apps grid, Most Used Apps,
 * Universal Search, Icon Editor, and Phone Web Remote with dedicated custom vector icons.
 */
object BuiltinApps {
    const val PKG_RECS = "pic.builtin.recommendations"
    const val PKG_BROWSER = "pic.builtin.browser"
    const val PKG_GALLERY = "pic.builtin.gallery"
    const val PKG_FILES = "pic.builtin.files"
    const val PKG_REMOTE = "pic.builtin.remote"
    const val PKG_STORAGE = "pic.builtin.storage"

    // Storage intentionally sits last (rightmost) in the built-in list.
    val all: List<BuiltinAppSpec> = listOf(
        BuiltinAppSpec(
            packageName = PKG_RECS,
            label = "Recommendations",
            category = AppCategory.STREAMING,
            iconRes = R.drawable.ic_app_recs,
            brandColor = 0xFF134E4A.toInt()
        ),
        BuiltinAppSpec(
            packageName = PKG_BROWSER,
            label = "Browser",
            category = AppCategory.UTILITY,
            iconRes = R.drawable.ic_app_browser,
            brandColor = 0xFF1A3A6E.toInt()
        ),
        BuiltinAppSpec(
            packageName = PKG_GALLERY,
            label = "Gallery",
            category = AppCategory.MEDIA,
            iconRes = R.drawable.ic_app_gallery,
            brandColor = 0xFF4F1F6B.toInt()
        ),
        BuiltinAppSpec(
            packageName = PKG_FILES,
            label = "File Explorer",
            category = AppCategory.UTILITY,
            iconRes = R.drawable.ic_app_files,
            brandColor = 0xFF134E4A.toInt()
        ),
        BuiltinAppSpec(
            packageName = PKG_REMOTE,
            label = "Phone Remote",
            category = AppCategory.UTILITY,
            iconRes = R.drawable.ic_app_remote,
            brandColor = 0xFF114E3E.toInt()
        ),
        BuiltinAppSpec(
            packageName = PKG_STORAGE,
            label = "Storage",
            category = AppCategory.UTILITY,
            iconRes = R.drawable.ic_app_storage,
            brandColor = 0xFF1E3A5F.toInt()
        )
    )

    private val byPackage: Map<String, BuiltinAppSpec> = all.associateBy { it.packageName }

    fun isBuiltin(packageName: String): Boolean = packageName in byPackage

    fun find(packageName: String): BuiltinAppSpec? = byPackage[packageName]
}
