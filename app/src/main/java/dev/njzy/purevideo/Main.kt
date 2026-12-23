package dev.njzy.purevideo

import androidx.compose.ui.graphics.Color
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.defaultColorScheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import dev.njzy.purevideo.ui.CINEMA_DIM_STAGE_ID
import dev.njzy.purevideo.ui.CinemaEnvironmentStage
import dev.njzy.purevideo.ui.HomePage

private val PureVideoObsidianScheme =
    defaultColorScheme(
        fillPrimary = Color(0xFF0E0F12),
        fillSecondary = Color(0xCC16171B),
        fillTertiary = Color(0x991E2025),
        fillLight = Color(0x1FFFFFFF),
        labelPrimaryLight = Color(0xF5FFFFFF),
        labelPrimary = Color(0xF5FFFFFF),
        labelSecondary = Color(0xA6FFFFFF),
        labelTertiary = Color(0x73FFFFFF),
        labelQuaternary = Color(0x4DFFFFFF),
        lightenHover = Color(0x1AFFFFFF),
        lightenPressed = Color(0x28FFFFFF),
        interaction = Color(0xFF72CEFF),
        dividerLine = Color(0x17FFFFFF),
    )

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme(colorScheme = PureVideoObsidianScheme) { HomePage() }
        }
        Stage(
            id = CINEMA_DIM_STAGE_ID,
            upperLimbRenderMode = UpperLimbRenderMode.Visible,
        ) {
            PicoTheme(colorScheme = PureVideoObsidianScheme) { CinemaEnvironmentStage() }
        }
    }
