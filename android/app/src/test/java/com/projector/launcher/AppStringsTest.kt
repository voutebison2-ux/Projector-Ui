package com.projector.launcher

import com.projector.launcher.core.AppCategory
import com.projector.launcher.core.AppIconStyle
import com.projector.launcher.core.AppLanguage
import com.projector.launcher.core.AppThemeMode
import com.projector.launcher.core.BuiltinApps
import com.projector.launcher.core.InterfaceStyle
import com.projector.launcher.core.ScreensaverMode
import com.projector.launcher.core.SeriesBackdropMode
import com.projector.launcher.core.i18n.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStringsTest {

    @Test
    fun frenchAndEnglishTranslationsAreDistinctAndComplete() {
        val en = AppStrings.of(AppLanguage.ENGLISH)
        val fr = AppStrings.of(AppLanguage.FRENCH)

        assertEquals("Home", en.navHome)
        assertEquals("Accueil", fr.navHome)
        assertNotEquals(en.navSettings, fr.navSettings)
        assertNotEquals(en.search, fr.search)
        assertNotEquals(en.appGallery, fr.appGallery)
        assertNotEquals(en.appRemote, fr.appRemote)
        assertNotEquals(en.recsHeading, fr.recsHeading)
        assertTrue(fr.settingLanguage.isNotBlank())
        assertTrue(fr.settingTheme.isNotBlank())
        assertNotEquals(en.recommendedApps, fr.recommendedApps)
        assertNotEquals(en.catConnections, fr.catConnections)
        assertNotEquals(en.catDisplay, fr.catDisplay)
        assertNotEquals(en.catAppSettings, fr.catAppSettings)
        assertNotEquals(en.settingAppIcons, fr.settingAppIcons)
        assertNotEquals(en.hdmiNoSignal, fr.hdmiNoSignal)
    }

    @Test
    fun helperLabelsTranslateEnumsBuiltinsAndVerdicts() {
        assertEquals("Sombre", AppStrings.themeLabel(AppThemeMode.DARK, AppLanguage.FRENCH))
        assertEquals("Clair", AppStrings.themeLabel(AppThemeMode.LIGHT, AppLanguage.FRENCH))
        assertEquals("Mat épuré", AppStrings.interfaceStyleLabel(InterfaceStyle.CLEAN_MATTE, AppLanguage.FRENCH))
        assertEquals("Ondulation", AppStrings.seriesModeLabel(SeriesBackdropMode.WATER_RIPPLE, AppLanguage.FRENCH))
        assertEquals("N&B pur auto", AppStrings.iconStyleLabel(AppIconStyle.AUTO_BW, AppLanguage.FRENCH))
        assertEquals("Diaporama", AppStrings.screensaverLabel(ScreensaverMode.PHOTO_FRAME, AppLanguage.FRENCH))
        assertEquals("Navigateur", AppStrings.builtinLabel(BuiltinApps.PKG_BROWSER, "Browser", AppLanguage.FRENCH))
        assertEquals("Utilitaires", AppStrings.categoryLabel(AppCategory.UTILITY, AppLanguage.FRENCH))
        assertEquals("Adoré", AppStrings.verdictLabel("LOVED", "Loved it", AppLanguage.FRENCH))
        assertEquals("Loved it", AppStrings.verdictLabel("LOVED", "Loved it", AppLanguage.ENGLISH))
    }
}
