package com.pxr.cymatic.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as AndroidFontFamily
import androidx.annotation.FontRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.pxr.cymatic.R
import com.pxr.cymatic.data.model.CjkFontVariant

private val pixelFontFamilies = CjkFontVariant.entries.associateWith { variant ->
    val resource = when (variant) {
        CjkFontVariant.JAPANESE -> R.font.fusion_pixel_ja
        CjkFontVariant.KOREAN -> R.font.fusion_pixel_ko
        CjkFontVariant.SIMPLIFIED_CHINESE -> R.font.fusion_pixel_zh_hans
    }
    FontFamily(FallbackFont(resource))
}

@Composable
internal fun defaultPixelFont(preferred: CjkFontVariant?): FontFamily {
    val locales = LocalConfiguration.current.locales
    return remember(preferred, locales) {
        val variant = preferred ?: (0 until locales.size()).firstNotNullOfOrNull { index ->
            CjkFontVariant.fromLanguageTag(locales[index].toLanguageTag())
        } ?: CjkFontVariant.SIMPLIFIED_CHINESE
        pixelFontFamilies.getValue(variant)
    }
}

@Composable
internal fun pixelFontForText(text: String?, languageTag: String? = null): FontFamily? =
    remember(text, languageTag) {
        val variant = CjkFontVariant.fromLanguageTag(languageTag)
            ?: text?.let(CjkFontVariant::fromText)
        variant?.let(pixelFontFamilies::getValue)
    }

private class FallbackFont(
    @param:FontRes val fallbackResId: Int,
) : AndroidFont(
    loadingStrategy = FontLoadingStrategy.Blocking,
    typefaceLoader = FallbackTypefaceLoader,
    variationSettings = FontVariation.Settings()
) {
    override val weight = FontWeight.Normal
    override val style = FontStyle.Normal
}

private object FallbackTypefaceLoader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
        if (font !is FallbackFont) return null
        return try {
            val pixelFont = Font.Builder(context.resources, R.font.pixel).build()
            val pixelFamily = AndroidFontFamily.Builder(pixelFont).build()

            val cjkFont = Font.Builder(context.resources, font.fallbackResId).build()
            val cjkFamily = AndroidFontFamily.Builder(cjkFont).build()

            Typeface.CustomFallbackBuilder(pixelFamily)
                .addCustomFallback(cjkFamily)
                .setSystemFallback("sans-serif")
                .build()
        } catch (e: Exception) {
            try {
                context.resources.getFont(R.font.pixel)
            } catch (ex: Exception) {
                Typeface.DEFAULT
            }
        }
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? {
        return loadBlocking(context, font)
    }
}
