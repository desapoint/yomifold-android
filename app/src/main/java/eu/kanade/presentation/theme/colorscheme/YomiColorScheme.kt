package eu.kanade.presentation.theme.colorscheme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import eu.kanade.tachiyomi.R

internal class YomiColorScheme(context: Context) : BaseColorScheme() {

    override val darkScheme by lazy {
        applyYomiPalette(context, Configuration.UI_MODE_NIGHT_YES, darkColorScheme())
    }

    override val lightScheme by lazy {
        applyYomiPalette(context, Configuration.UI_MODE_NIGHT_NO, lightColorScheme())
    }

    private fun applyYomiPalette(context: Context, nightMode: Int, scheme: ColorScheme): ColorScheme {
        val configuration = context.resources.configuration
        val colorContext = if (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == nightMode) {
            context
        } else {
            val override = Configuration()
            override.uiMode = nightMode
            context.createConfigurationContext(override)
        }

        fun color(id: Int) = Color(colorContext.getColor(id))

        val primary = color(R.color.yomi_primary)
        val onPrimary = color(R.color.yomi_on_primary)
        val primaryContainer = color(R.color.yomi_primary_container)
        val onPrimaryContainer = color(R.color.yomi_on_primary_container)
        val surface = color(R.color.yomi_surface)
        val onSurface = color(R.color.yomi_on_surface)
        val surfaceContainer = color(R.color.yomi_surface_container)
        return scheme.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = color(R.color.yomi_inverse_primary),
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = primaryContainer,
            onSecondaryContainer = onPrimaryContainer,
            tertiary = color(R.color.yomi_tertiary),
            onTertiary = color(R.color.yomi_on_tertiary),
            tertiaryContainer = color(R.color.yomi_tertiary_container),
            onTertiaryContainer = color(R.color.yomi_on_tertiary_container),
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceContainer,
            onSurfaceVariant = color(R.color.yomi_on_surface_variant),
            surfaceTint = primary,
            inverseSurface = color(R.color.yomi_inverse_surface),
            inverseOnSurface = color(R.color.yomi_inverse_on_surface),
            error = color(R.color.yomi_error),
            onError = color(R.color.yomi_on_error),
            errorContainer = color(R.color.yomi_error_container),
            onErrorContainer = color(R.color.yomi_on_error_container),
            outline = color(R.color.yomi_outline),
            outlineVariant = color(R.color.yomi_outline_variant),
            scrim = color(R.color.yomi_scrim),
            surfaceBright = color(R.color.yomi_surface_bright),
            surfaceDim = color(R.color.yomi_surface_dim),
            surfaceContainerLowest = color(R.color.yomi_surface_container_lowest),
            surfaceContainerLow = color(R.color.yomi_surface_container_low),
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = color(R.color.yomi_surface_container_high),
            surfaceContainerHighest = color(R.color.yomi_surface_container_highest),
        )
    }
}
