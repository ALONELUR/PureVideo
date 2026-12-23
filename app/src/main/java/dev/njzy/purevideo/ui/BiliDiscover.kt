package dev.njzy.purevideo.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.tween
import dev.njzy.purevideo.core.model.NavigationNode
import dev.njzy.purevideo.core.source.bili.BILI_DISCOVER_COMMON_ITEMS
import dev.njzy.purevideo.core.source.bili.BILI_DISCOVER_INDEX_ITEMS
import dev.njzy.purevideo.core.source.bili.BILI_DISCOVER_ZONE_ITEMS

/**
 * Multi-color illustrated zone icons modeled faithfully after Bilibili's official zone icon set.
 */
internal object BiliDiscoverColorIcons {
    private fun colorIcon(name: String, draw: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 48.dp, 48.dp, 48f, 48f).apply(draw).build()

    // 1. 番剧: Warm yellow cute Bili TV with orange antennas & play circle
    val AnimeTv: ImageVector by lazy {
        colorIcon("ColorAnimeTv") {
            path(stroke = SolidColor(Color(0xFFEB9834)), strokeLineWidth = 3.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(16f, 8f); lineTo(21.5f, 14f)
                moveTo(32f, 8f); lineTo(26.5f, 14f)
            }
            path(fill = SolidColor(Color(0xFFFFD86B))) {
                moveTo(11f, 13.5f); lineTo(37f, 13.5f); quadTo(42f, 13.5f, 42f, 18.5f)
                lineTo(42f, 35.5f); quadTo(42f, 40.5f, 37f, 40.5f)
                lineTo(11f, 40.5f); quadTo(6f, 40.5f, 6f, 35.5f)
                lineTo(6f, 18.5f); quadTo(6f, 13.5f, 11f, 13.5f); close()
            }
            path(fill = SolidColor(Color(0xFFF39C38))) {
                moveTo(31.5f, 27f); arcTo(7.5f, 7.5f, 0f, true, true, 16.5f, 27f)
                arcTo(7.5f, 7.5f, 0f, true, true, 31.5f, 27f); close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(22f, 23.2f); lineTo(28.5f, 27f); lineTo(22f, 30.8f); close()
            }
        }
    }

    // 2. 影视: Periwinkle-purple film frame with light sprockets & twin golden sparkles
    val MovieFilm: ImageVector by lazy {
        colorIcon("ColorMovieFilm") {
            path(fill = SolidColor(Color(0xFF7B77EC))) {
                moveTo(10f, 10f); lineTo(38f, 10f); quadTo(42f, 10f, 42f, 14f)
                lineTo(42f, 34f); quadTo(42f, 38f, 38f, 38f)
                lineTo(10f, 38f); quadTo(6f, 38f, 6f, 34f)
                lineTo(6f, 14f); quadTo(6f, 10f, 10f, 10f); close()
            }
            path(fill = SolidColor(Color(0xFFA9A5FA))) {
                moveTo(11f, 13f); lineTo(15f, 13f); lineTo(15f, 16.5f); lineTo(11f, 16.5f); close()
                moveTo(22f, 13f); lineTo(26f, 13f); lineTo(26f, 16.5f); lineTo(22f, 16.5f); close()
                moveTo(33f, 13f); lineTo(37f, 13f); lineTo(37f, 16.5f); lineTo(33f, 16.5f); close()
                moveTo(11f, 31.5f); lineTo(15f, 31.5f); lineTo(15f, 35f); lineTo(11f, 35f); close()
                moveTo(22f, 31.5f); lineTo(26f, 31.5f); lineTo(26f, 35f); lineTo(22f, 35f); close()
                moveTo(33f, 31.5f); lineTo(37f, 31.5f); lineTo(37f, 35f); lineTo(33f, 35f); close()
            }
            path(fill = SolidColor(Color(0xFFFFD868))) {
                moveTo(20f, 18f); lineTo(21.6f, 22.4f); lineTo(26f, 24f); lineTo(21.6f, 25.6f)
                lineTo(20f, 30f); lineTo(18.4f, 25.6f); lineTo(14f, 24f); lineTo(18.4f, 22.4f); close()
            }
            path(fill = SolidColor(Color(0xFFFFE79A))) {
                moveTo(31f, 19.5f); lineTo(32f, 22.2f); lineTo(34.7f, 23.2f); lineTo(32f, 24.2f)
                lineTo(31f, 26.9f); lineTo(30f, 24.2f); lineTo(27.3f, 23.2f); lineTo(30f, 22.2f); close()
            }
        }
    }

    // 3. 动画: Soft indigo rounded square with vibrant golden play triangle
    val AnimationPlay: ImageVector by lazy {
        colorIcon("ColorAnimationPlay") {
            path(fill = SolidColor(Color(0xFF757AF5))) {
                moveTo(12f, 8f); lineTo(36f, 8f); quadTo(41f, 8f, 41f, 13f)
                lineTo(41f, 35f); quadTo(41f, 40f, 36f, 40f)
                lineTo(12f, 40f); quadTo(7f, 40f, 7f, 35f)
                lineTo(7f, 13f); quadTo(7f, 8f, 12f, 8f); close()
            }
            path(fill = SolidColor(Color(0xFF9EA2FF))) {
                moveTo(12f, 8f); lineTo(19f, 8f); lineTo(19f, 40f); lineTo(12f, 40f)
                quadTo(7f, 40f, 7f, 35f); lineTo(7f, 13f); quadTo(7f, 8f, 12f, 8f); close()
            }
            path(fill = SolidColor(Color(0xFFFFD55A))) {
                moveTo(21f, 16.5f); lineTo(34f, 24f); lineTo(21f, 31.5f); close()
            }
        }
    }

    // 4. 国创: Coral-pink calabash/peach with bright green leaf
    val GuochuangGourd: ImageVector by lazy {
        colorIcon("ColorGuochuangGourd") {
            path(fill = SolidColor(Color(0xFF52D186))) {
                moveTo(27.5f, 13.5f); quadTo(30f, 6.5f, 36.5f, 7f)
                quadTo(35.5f, 13.5f, 27.5f, 13.5f); close()
            }
            path(fill = SolidColor(Color(0xFFFF5C80))) {
                moveTo(28.5f, 13.5f); quadTo(35.5f, 15.5f, 34.5f, 23f)
                quadTo(33.5f, 29.5f, 26.5f, 36.5f); quadTo(20f, 42.5f, 13.5f, 37.5f)
                quadTo(8f, 33f, 12f, 25.5f); quadTo(15f, 20f, 21f, 16.5f)
                quadTo(24.5f, 12.5f, 28.5f, 13.5f); close()
            }
            path(fill = SolidColor(Color(0xFFFF8DA7))) {
                moveTo(16.5f, 27f); quadTo(18.5f, 23f, 22f, 22f)
                quadTo(20f, 26.5f, 17.5f, 29.5f); close()
            }
        }
    }

    // 5. 音乐: Sky-blue headband headphones with mint-cyan earcups
    val MusicHeadphones: ImageVector by lazy {
        colorIcon("ColorMusicHeadphones") {
            path(stroke = SolidColor(Color(0xFF33B2FF)), strokeLineWidth = 4.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(11f, 28f); arcTo(13f, 13f, 0f, false, true, 37f, 28f)
            }
            path(fill = SolidColor(Color(0xFF38D4B0))) {
                moveTo(9f, 24f); lineTo(14f, 24f); quadTo(16.5f, 24f, 16.5f, 26.5f)
                lineTo(16.5f, 36.5f); quadTo(16.5f, 39f, 14f, 39f)
                lineTo(9f, 39f); quadTo(6.5f, 39f, 6.5f, 36.5f)
                lineTo(6.5f, 26.5f); quadTo(6.5f, 24f, 9f, 24f); close()
                moveTo(34f, 24f); lineTo(39f, 24f); quadTo(41.5f, 24f, 41.5f, 26.5f)
                lineTo(41.5f, 36.5f); quadTo(41.5f, 39f, 39f, 39f)
                lineTo(34f, 39f); quadTo(31.5f, 39f, 31.5f, 36.5f)
                lineTo(31.5f, 26.5f); quadTo(31.5f, 24f, 34f, 24f); close()
            }
            path(fill = SolidColor(Color(0xFFA8F5E3))) {
                moveTo(14f, 26.5f); lineTo(16.5f, 26.5f); lineTo(16.5f, 36.5f); lineTo(14f, 36.5f); close()
                moveTo(31.5f, 26.5f); lineTo(34f, 26.5f); lineTo(34f, 36.5f); lineTo(31.5f, 36.5f); close()
            }
        }
    }

    // 6. 舞蹈: Crimson-pink traditional folding fan with light ribs
    val DanceFan: ImageVector by lazy {
        colorIcon("ColorDanceFan") {
            path(fill = SolidColor(Color(0xFFFF5C80))) {
                moveTo(6f, 26f); quadTo(24f, 7f, 42f, 26f); lineTo(24f, 37f); close()
            }
            path(stroke = SolidColor(Color(0xFFFFB8C8)), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(24f, 37f); lineTo(15f, 21f)
                moveTo(24f, 37f); lineTo(24f, 17f)
                moveTo(24f, 37f); lineTo(33f, 21f)
            }
            path(fill = SolidColor(Color(0xFFFFE1A8))) {
                moveTo(20.5f, 34f); lineTo(27.5f, 34f); lineTo(26f, 40f); lineTo(22f, 40f); close()
            }
        }
    }

    // 7. 游戏: Iconic bright green pixel Creeper face
    val GameCreeper: ImageVector by lazy {
        colorIcon("ColorGameCreeper") {
            path(fill = SolidColor(Color(0xFF53DA87))) {
                moveTo(11f, 9f); lineTo(37f, 9f); quadTo(40f, 9f, 40f, 12f)
                lineTo(40f, 36f); quadTo(40f, 39f, 37f, 39f)
                lineTo(11f, 39f); quadTo(8f, 39f, 8f, 36f)
                lineTo(8f, 12f); quadTo(8f, 9f, 11f, 9f); close()
            }
            path(fill = SolidColor(Color(0xFF1F7A46))) {
                moveTo(13.5f, 16f); lineTo(20.5f, 16f); lineTo(20.5f, 23f); lineTo(13.5f, 23f); close()
                moveTo(27.5f, 16f); lineTo(34.5f, 16f); lineTo(34.5f, 23f); lineTo(27.5f, 23f); close()
                moveTo(20.5f, 23f); lineTo(27.5f, 23f); lineTo(27.5f, 33f); lineTo(20.5f, 33f); close()
                moveTo(17f, 26.5f); lineTo(20.5f, 26.5f); lineTo(20.5f, 35.5f); lineTo(17f, 35.5f); close()
                moveTo(27.5f, 26.5f); lineTo(31f, 26.5f); lineTo(31f, 35.5f); lineTo(27.5f, 35.5f); close()
            }
        }
    }

    // 8. 知识: Bold warm orange-amber lightbulb with crisp white ? and sparkle
    val KnowledgeBulb: ImageVector by lazy {
        colorIcon("ColorKnowledgeBulb") {
            path(fill = SolidColor(Color(0xFFFF8624))) {
                moveTo(24f, 8.5f)
                quadTo(36f, 8.5f, 36f, 20.5f)
                quadTo(36f, 27.5f, 30.8f, 31.2f)
                lineTo(30.8f, 35f)
                lineTo(17.2f, 35f)
                lineTo(17.2f, 31.2f)
                quadTo(12f, 27.5f, 12f, 20.5f)
                quadTo(12f, 8.5f, 24f, 8.5f)
                close()
            }
            path(fill = SolidColor(Color(0xFFE06F1B))) {
                moveTo(18.5f, 36.8f); lineTo(29.5f, 36.8f); quadTo(29.5f, 41f, 24f, 41f)
                quadTo(18.5f, 41f, 18.5f, 36.8f); close()
            }
            path(fill = SolidColor(Color(0xFFFFB938))) {
                moveTo(39f, 9.5f); lineTo(40.1f, 12.4f); lineTo(43f, 13.5f); lineTo(40.1f, 14.6f)
                lineTo(39f, 17.5f); lineTo(37.9f, 14.6f); lineTo(35f, 13.5f); lineTo(37.9f, 12.4f); close()
            }
            path(stroke = SolidColor(Color.White), strokeLineWidth = 3.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20.5f, 18.2f); quadTo(20.5f, 14.5f, 24.2f, 14.5f)
                quadTo(27.8f, 14.5f, 27.8f, 17.8f); quadTo(27.8f, 20.5f, 24f, 22f); lineTo(24f, 24.5f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(25.9f, 28.8f); arcTo(1.9f, 1.9f, 0f, true, true, 22.1f, 28.8f)
                arcTo(1.9f, 1.9f, 0f, true, true, 25.9f, 28.8f); close()
            }
        }
    }

    // 9. 科技: Vivid sky-blue UFO saucer with dome & golden underglow
    val TechUfo: ImageVector by lazy {
        colorIcon("ColorTechUfo") {
            path(fill = SolidColor(Color(0xFFFFD85A))) {
                moveTo(17f, 31f); lineTo(31f, 31f); lineTo(29f, 38.5f); quadTo(24f, 41f, 19f, 38.5f); close()
            }
            path(fill = SolidColor(Color(0xFF7CD4FF))) {
                moveTo(14f, 24f); arcTo(10f, 10.5f, 0f, false, true, 34f, 24f); close()
            }
            path(fill = SolidColor(Color(0xFF2FA4F0))) {
                moveTo(6f, 26f); quadTo(24f, 19f, 42f, 26f); quadTo(42f, 33f, 24f, 33f)
                quadTo(6f, 33f, 6f, 26f); close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(16.5f, 27.5f); arcTo(1.8f, 1.8f, 0f, true, true, 12.9f, 27.5f); arcTo(1.8f, 1.8f, 0f, true, true, 16.5f, 27.5f)
                moveTo(25.8f, 28.5f); arcTo(1.8f, 1.8f, 0f, true, true, 22.2f, 28.5f); arcTo(1.8f, 1.8f, 0f, true, true, 25.8f, 28.5f)
                moveTo(35.1f, 27.5f); arcTo(1.8f, 1.8f, 0f, true, true, 31.5f, 27.5f); arcTo(1.8f, 1.8f, 0f, true, true, 35.1f, 27.5f)
            }
        }
    }

    // 10. 资讯: Sky-cyan news card with play header & white lines
    val InfoNews: ImageVector by lazy {
        colorIcon("ColorInfoNews") {
            path(fill = SolidColor(Color(0xFF2AB8E8))) {
                moveTo(11f, 9f); lineTo(34f, 9f); quadTo(37f, 9f, 37f, 12f)
                lineTo(37f, 39f); lineTo(12f, 39f); quadTo(8f, 39f, 8f, 35f)
                lineTo(8f, 12f); quadTo(8f, 9f, 11f, 9f); close()
            }
            path(fill = SolidColor(Color(0xFF6CD6F8))) {
                moveTo(37f, 15f); lineTo(41f, 15f); lineTo(41f, 35f); quadTo(41f, 39f, 37f, 39f); close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(15f, 15f); lineTo(24f, 20f); lineTo(15f, 25f); close()
            }
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(14f, 30f); lineTo(31f, 30f)
                moveTo(14f, 34.5f); lineTo(25f, 34.5f)
            }
        }
    }

    // 11. 汽车: Bright cyan front car with dark windshield & glowing headlights
    val CarBlue: ImageVector by lazy {
        colorIcon("ColorCarBlue") {
            path(fill = SolidColor(Color(0xFF28B4EE))) {
                moveTo(11f, 22f); lineTo(14.5f, 13.5f); quadTo(15.5f, 11f, 18.5f, 11f)
                lineTo(29.5f, 11f); quadTo(32.5f, 11f, 33.5f, 13.5f); lineTo(37f, 22f)
                lineTo(39.5f, 22f); quadTo(42f, 22f, 42f, 24.5f)
                lineTo(42f, 34f); quadTo(42f, 36.5f, 39.5f, 36.5f)
                lineTo(8.5f, 36.5f); quadTo(6f, 36.5f, 6f, 34f)
                lineTo(6f, 24.5f); quadTo(6f, 22f, 8.5f, 22f); close()
                moveTo(10f, 36.5f); lineTo(16f, 36.5f); lineTo(16f, 40f); lineTo(10f, 40f); close()
                moveTo(32f, 36.5f); lineTo(38f, 36.5f); lineTo(38f, 40f); lineTo(32f, 40f); close()
            }
            path(fill = SolidColor(Color(0xFFA8E6FF))) {
                moveTo(16.5f, 15f); lineTo(31.5f, 15f); lineTo(34f, 21.5f); lineTo(14f, 21.5f); close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(15.5f, 29f); arcTo(2.4f, 2.4f, 0f, true, true, 10.7f, 29f); arcTo(2.4f, 2.4f, 0f, true, true, 15.5f, 29f)
                moveTo(37.3f, 29f); arcTo(2.4f, 2.4f, 0f, true, true, 32.5f, 29f); arcTo(2.4f, 2.4f, 0f, true, true, 37.3f, 29f)
            }
        }
    }

    // 12. 运动: Vivid emerald-green running figure
    val SportsRunner: ImageVector by lazy {
        colorIcon("ColorSportsRunner") {
            path(fill = SolidColor(Color(0xFF33CC7E))) {
                moveTo(33.5f, 12.5f); arcTo(4.2f, 4.2f, 0f, true, true, 25.1f, 12.5f)
                arcTo(4.2f, 4.2f, 0f, true, true, 33.5f, 12.5f); close()
            }
            path(stroke = SolidColor(Color(0xFF33CC7E)), strokeLineWidth = 4.4f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 21f); lineTo(22.5f, 17.5f); lineTo(31f, 21f); lineTo(36f, 17f)
                moveTo(26f, 19.5f); lineTo(22.5f, 28.5f); lineTo(30.5f, 31.5f); lineTo(28.5f, 39.5f)
                moveTo(22.5f, 28.5f); lineTo(15.5f, 34f); lineTo(11f, 32.5f)
            }
        }
    }

    // 13. 生活: Cute plump golden rubber duck with orange beak
    val LifeDuck: ImageVector by lazy {
        colorIcon("ColorLifeDuck") {
            path(fill = SolidColor(Color(0xFFFF7B29))) {
                moveTo(8f, 18.5f); lineTo(16f, 16.5f); lineTo(16f, 22f); lineTo(8.5f, 21f); close()
            }
            path(fill = SolidColor(Color(0xFFFFBC2E))) {
                moveTo(21.5f, 10f); quadTo(29f, 10f, 29f, 17.5f); quadTo(29f, 21.5f, 26.5f, 24f)
                quadTo(31f, 24.5f, 34f, 21.5f); quadTo(39.5f, 21.5f, 39.5f, 29f)
                quadTo(39.5f, 39.5f, 24.5f, 39.5f); quadTo(11.5f, 39.5f, 11.5f, 30.5f)
                quadTo(11.5f, 24.5f, 16.5f, 23f); quadTo(14f, 20.5f, 14f, 17.5f)
                quadTo(14f, 10f, 21.5f, 10f); close()
            }
            path(fill = SolidColor(Color(0xFF473318))) {
                moveTo(21.2f, 16.5f); arcTo(1.7f, 1.7f, 0f, true, true, 17.8f, 16.5f)
                arcTo(1.7f, 1.7f, 0f, true, true, 21.2f, 16.5f); close()
            }
        }
    }

    // 14. 美食: Crisp warm orange gourmet bowl with golden top
    val FoodBowl: ImageVector by lazy {
        colorIcon("ColorFoodBowl") {
            path(fill = SolidColor(Color(0xFFFF882A))) {
                moveTo(13f, 24f); quadTo(14.5f, 10.5f, 24f, 10.5f); quadTo(33.5f, 10.5f, 35f, 24f); close()
            }
            path(fill = SolidColor(Color(0xFFFFD056))) {
                moveTo(7.5f, 22.5f); lineTo(40.5f, 22.5f); quadTo(39.5f, 38f, 24f, 38f)
                quadTo(8.5f, 38f, 7.5f, 22.5f); close()
            }
            path(fill = SolidColor(Color(0xFFE86C24))) {
                moveTo(16.5f, 37.5f); lineTo(31.5f, 37.5f); lineTo(30f, 41f); lineTo(18f, 41f); close()
            }
        }
    }

    // 15. 动物圈: Sakura-pink cute animal paw with soft inner pads
    val AnimalPaw: ImageVector by lazy {
        colorIcon("ColorAnimalPaw") {
            path(fill = SolidColor(Color(0xFFFF6E92))) {
                moveTo(13.5f, 27.5f); quadTo(24f, 18.5f, 34.5f, 27.5f)
                quadTo(38.5f, 32f, 35.5f, 36.8f); quadTo(32f, 40.5f, 24f, 38.5f)
                quadTo(16f, 40.5f, 12.5f, 36.8f); quadTo(9.5f, 32f, 13.5f, 27.5f); close()
                moveTo(15f, 21f); arcTo(4f, 4.8f, 0f, true, true, 7f, 21f); arcTo(4f, 4.8f, 0f, true, true, 15f, 21f)
                moveTo(23f, 14.5f); arcTo(4f, 4.8f, 0f, true, true, 15f, 14.5f); arcTo(4f, 4.8f, 0f, true, true, 23f, 14.5f)
                moveTo(33f, 14.5f); arcTo(4f, 4.8f, 0f, true, true, 25f, 14.5f); arcTo(4f, 4.8f, 0f, true, true, 33f, 14.5f)
                moveTo(41f, 21f); arcTo(4f, 4.8f, 0f, true, true, 33f, 21f); arcTo(4f, 4.8f, 0f, true, true, 41f, 21f)
            }
            path(fill = SolidColor(Color(0xFFFFC2D2))) {
                moveTo(18.5f, 30.5f); quadTo(24f, 26f, 29.5f, 30.5f)
                quadTo(31f, 34.5f, 24f, 34.5f); quadTo(17f, 34.5f, 18.5f, 30.5f); close()
            }
        }
    }

    // 16. 鬼畜: Pink fluffy lion/cloud mascot face
    val KichikuFace: ImageVector by lazy {
        colorIcon("ColorKichikuFace") {
            path(fill = SolidColor(Color(0xFFFF5C80))) {
                moveTo(24f, 8f); quadTo(31f, 8f, 33f, 13f); quadTo(40f, 14f, 40f, 22f)
                quadTo(42f, 29f, 36f, 34f); quadTo(33f, 40f, 24f, 39f)
                quadTo(15f, 40f, 12f, 34f); quadTo(6f, 29f, 8f, 22f)
                quadTo(8f, 14f, 15f, 13f); quadTo(17f, 8f, 24f, 8f); close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(33f, 24.5f); arcTo(9f, 8.5f, 0f, true, true, 15f, 24.5f)
                arcTo(9f, 8.5f, 0f, true, true, 33f, 24.5f); close()
            }
            path(fill = SolidColor(Color(0xFFFF5C80))) {
                moveTo(21.5f, 23f); arcTo(1.7f, 1.7f, 0f, true, true, 18.1f, 23f); arcTo(1.7f, 1.7f, 0f, true, true, 21.5f, 23f)
                moveTo(29.9f, 23f); arcTo(1.7f, 1.7f, 0f, true, true, 26.5f, 23f); arcTo(1.7f, 1.7f, 0f, true, true, 29.9f, 23f)
            }
        }
    }

    // 17. 时尚: Vivid coral-pink chic dress silhouette
    val FashionDress: ImageVector by lazy {
        colorIcon("ColorFashionDress") {
            path(fill = SolidColor(Color(0xFFFF5680))) {
                moveTo(15f, 10f); lineTo(20.5f, 10f); lineTo(24f, 14f); lineTo(27.5f, 10f)
                lineTo(33f, 10f); lineTo(30.5f, 20f); lineTo(37.5f, 37.5f)
                quadTo(24f, 41f, 10.5f, 37.5f); lineTo(17.5f, 20f); close()
            }
            path(fill = SolidColor(Color(0xFFFFB2C8))) {
                moveTo(17.5f, 19.5f); lineTo(30.5f, 19.5f); lineTo(31.2f, 22.5f); lineTo(16.8f, 22.5f); close()
            }
        }
    }

    // 18. 娱乐: Coral magic wand with golden 5-point star
    val EntStarWand: ImageVector by lazy {
        colorIcon("ColorEntStarWand") {
            path(stroke = SolidColor(Color(0xFFFF668C)), strokeLineWidth = 4.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(11f, 38f); lineTo(26f, 23f)
            }
            path(fill = SolidColor(Color(0xFFFFD54F))) {
                moveTo(30f, 8f); lineTo(32.8f, 14.5f); lineTo(39.8f, 15.2f)
                lineTo(34.5f, 19.8f); lineTo(36f, 26.8f); lineTo(30f, 23.2f)
                lineTo(24f, 26.8f); lineTo(25.5f, 19.8f); lineTo(20.2f, 15.2f)
                lineTo(27.2f, 14.5f); close()
            }
        }
    }

    // 19. 纪录片: Sky-cyan whale with warm golden belly
    val DocWhale: ImageVector by lazy {
        colorIcon("ColorDocWhale") {
            path(fill = SolidColor(Color(0xFF28B6EC))) {
                moveTo(10f, 27f); quadTo(10f, 15.5f, 22.5f, 15.5f)
                quadTo(33f, 15.5f, 35.5f, 24.5f); quadTo(40f, 23f, 42f, 18.5f)
                quadTo(42.5f, 27f, 36f, 32f); quadTo(30f, 37f, 19.5f, 37f)
                quadTo(10f, 37f, 10f, 27f); close()
            }
            path(fill = SolidColor(Color(0xFFFFD460))) {
                moveTo(11.5f, 30f); quadTo(19f, 29f, 26f, 34.5f)
                quadTo(16f, 37.5f, 11.5f, 30f); close()
            }
            path(stroke = SolidColor(Color(0xFF6CD6FF)), strokeLineWidth = 2.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(20f, 15f); quadTo(19f, 10f, 15.5f, 10.5f)
                moveTo(20f, 15f); quadTo(21f, 10f, 24.5f, 10.5f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(17.5f, 24f); arcTo(1.7f, 1.7f, 0f, true, true, 14.1f, 24f); arcTo(1.7f, 1.7f, 0f, true, true, 17.5f, 24f)
            }
        }
    }

    // 20. 电影: White 3D cinema glasses with red & cyan lenses
    val FilmGlasses3D: ImageVector by lazy {
        colorIcon("ColorFilmGlasses3D") {
            path(fill = SolidColor(Color.White)) {
                moveTo(8f, 18f); lineTo(40f, 18f); quadTo(42f, 18f, 42f, 20.5f)
                lineTo(42f, 32.5f); quadTo(42f, 35.5f, 38.5f, 35.5f)
                lineTo(29f, 35.5f); lineTo(24f, 30.5f); lineTo(19f, 35.5f)
                lineTo(9.5f, 35.5f); quadTo(6f, 35.5f, 6f, 32.5f)
                lineTo(6f, 20.5f); quadTo(6f, 18f, 8f, 18f); close()
            }
            path(stroke = SolidColor(Color.White), strokeLineWidth = 3f, strokeLineCap = StrokeCap.Round) {
                moveTo(8.5f, 19f); lineTo(12f, 12f)
                moveTo(39.5f, 19f); lineTo(36f, 12f)
            }
            path(fill = SolidColor(Color(0xFFFF4F7E))) {
                moveTo(9.5f, 21.5f); lineTo(21.5f, 21.5f); lineTo(21.5f, 31.5f); lineTo(9.5f, 31.5f); close()
            }
            path(fill = SolidColor(Color(0xFF34C4EE))) {
                moveTo(26.5f, 21.5f); lineTo(38.5f, 21.5f); lineTo(38.5f, 31.5f); lineTo(26.5f, 31.5f); close()
            }
        }
    }

    fun iconForZone(key: String): ImageVector =
        when (key) {
            "anime" -> AnimeTv
            "movie" -> MovieFilm
            "animation" -> AnimationPlay
            "guochuang" -> GuochuangGourd
            "music" -> MusicHeadphones
            "dance" -> DanceFan
            "game" -> GameCreeper
            "knowledge" -> KnowledgeBulb
            "tech" -> TechUfo
            "info" -> InfoNews
            "car" -> CarBlue
            "sports" -> SportsRunner
            "life" -> LifeDuck
            "food" -> FoodBowl
            "animal" -> AnimalPaw
            "kichiku" -> KichikuFace
            "fashion" -> FashionDress
            "ent" -> EntStarWand
            "doc" -> DocWhale
            "film" -> FilmGlasses3D
            else -> AnimeTv
        }

    data class PastelTileColors(
        val topLeft: Color,
        val bottomRight: Color,
    )

    /** Crystal-clear, pure, high-clarity pastel-jewel fills (zero grey dust, zero muddy brown/olive). */
    fun pastelForZone(key: String): PastelTileColors =
        when (key) {
            // Row 1
            "anime" -> PastelTileColors(Color(0xFFFFD892), Color(0xFFF3B764))
            "movie" -> PastelTileColors(Color(0xFFB3A9FF), Color(0xFF887DF2))
            "animation" -> PastelTileColors(Color(0xFF94C2FF), Color(0xFF669CF5))
            "guochuang" -> PastelTileColors(Color(0xFFFF9BB9), Color(0xFFF0739A))
            "music" -> PastelTileColors(Color(0xFF7BE6E2), Color(0xFF4CCAC8))
            // Row 2
            "dance" -> PastelTileColors(Color(0xFFFFA0BC), Color(0xFFEA769A))
            "game" -> PastelTileColors(Color(0xFF7EEBB9), Color(0xFF4CD196))
            "knowledge" -> PastelTileColors(Color(0xFFFFE28E), Color(0xFFF2C258))
            "tech" -> PastelTileColors(Color(0xFF82D0FF), Color(0xFF52A8F5))
            "info" -> PastelTileColors(Color(0xFF7AE8EB), Color(0xFF48C9D4))
            // Row 3
            "car" -> PastelTileColors(Color(0xFF8EB9FF), Color(0xFF5E90EC))
            "sports" -> PastelTileColors(Color(0xFF84ECAC), Color(0xFF52D186))
            "life" -> PastelTileColors(Color(0xFFA8EC9E), Color(0xFF78D26E))
            "food" -> PastelTileColors(Color(0xFFFFC488), Color(0xFFF49A54))
            "animal" -> PastelTileColors(Color(0xFFFFAACE), Color(0xFFEF7EB0))
            // Row 4
            "kichiku" -> PastelTileColors(Color(0xFFFF98AA), Color(0xFFEA6B84))
            "fashion" -> PastelTileColors(Color(0xFFF7A2E2), Color(0xFFDC74C4))
            "ent" -> PastelTileColors(Color(0xFFBCAAFF), Color(0xFF9278F2))
            "doc" -> PastelTileColors(Color(0xFF7BD6F2), Color(0xFF4AB4DC))
            "film" -> PastelTileColors(Color(0xFF9DB2FF), Color(0xFF708BF0))
            else -> PastelTileColors(Color(0xFFA8C2F0), Color(0xFF7B9CE0))
        }
}

private val discoverPillGlass =
    Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.20f),
        1.0f to Color.White.copy(alpha = 0.11f),
    )

private val discoverPillGlassHover =
    Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.30f),
        1.0f to Color.White.copy(alpha = 0.18f),
    )

private val discoverPillSpecularRim =
    Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.44f),
        0.45f to Color.White.copy(alpha = 0.14f),
        1.0f to Color.White.copy(alpha = 0.06f),
    )

private val discoverTileSheen =
    Brush.linearGradient(
        0.0f to Color.White.copy(alpha = 0.24f),
        0.48f to Color.White.copy(alpha = 0.03f),
        1.0f to Color.Transparent,
    )

private val discoverTileSpecularRim =
    Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.50f),
        0.50f to Color.White.copy(alpha = 0.14f),
        1.0f to Color.White.copy(alpha = 0.05f),
    )

private val discoverLabelShadow =
    Shadow(
        color = Color.Black.copy(alpha = 0.18f),
        offset = Offset(0f, 1.5f),
        blurRadius = 6f,
    )

private val discoverPillShadow =
    Shadow(
        color = Color.Black.copy(alpha = 0.14f),
        offset = Offset(0f, 1f),
        blurRadius = 4f,
    )

@Composable
fun BiliDiscoverView(l: Library, winW: Dp) {
    val zoneCols = 5
    Box(Modifier.fillMaxSize()) {
        // Dreamy ambient aurora backdrop (deep slate-blue + soft lavender/magenta/teal glow, zero dead flat grey wall)
        DiscoverAuroraBackdrop(Modifier.matchParentSize())

        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 46.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Group 1: 常用 (4 bright milky-frosted glass pills, big centered icon + bold label)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DiscoverSectionHeading("常用")
                Row(
                    Modifier.fillMaxWidth(0.84f),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    BILI_DISCOVER_COMMON_ITEMS.forEach { item ->
                        DiscoverFrostedPill(
                            title = item.name,
                            icon = BiliSpatialIcons.iconForZone(item.iconKey),
                            height = 78.dp,
                            cornerRadius = 20.dp,
                            iconSize = 26.dp,
                            fontSize = 21.5.sp,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (item.id.startsWith("me:") && !l.s.isLoggedInBili) {
                                l.modal("扫码登录")
                            } else {
                                l.visit(NavigationNode(item.id, item.name))
                            }
                        }
                    }
                }
            }

            // Group 2: 索引 (5 bright milky-frosted glass search pills aligned with 5-column zones below)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DiscoverSectionHeading("索引")
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    BILI_DISCOVER_INDEX_ITEMS.forEach { item ->
                        DiscoverFrostedPill(
                            title = item.name,
                            icon = icons.Search,
                            height = 74.dp,
                            cornerRadius = 19.dp,
                            iconSize = 24.dp,
                            fontSize = 21.sp,
                            modifier = Modifier.weight(1f),
                        ) {
                            l.visit(NavigationNode(item.id, "${item.name}索引"))
                        }
                    }
                }
            }

            // Group 3: 分区 (5x4 = 20 large bright macaron pastel tiles with direct multi-color icons & bold bottom-right labels)
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                DiscoverSectionHeading("分区")
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    BILI_DISCOVER_ZONE_ITEMS.chunked(zoneCols).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            row.forEach { zone ->
                                DiscoverMacaronTile(
                                    title = zone.name,
                                    icon = BiliDiscoverColorIcons.iconForZone(zone.iconKey),
                                    colors = BiliDiscoverColorIcons.pastelForZone(zone.iconKey),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    l.visit(NavigationNode(zone.id, zone.name))
                                }
                            }
                            repeat(zoneCols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun DiscoverAuroraBackdrop(modifier: Modifier = Modifier) {
    // Keep PICO OS 6 native spatial glass translucent — only add soft luminous ambient blooms (never an opaque slab!)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(
            brush =
                Brush.radialGradient(
                    colors = listOf(Color(0xFF4C80FF).copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.14f),
                    radius = w * 0.46f,
                ),
            radius = w * 0.46f,
            center = Offset(w * 0.18f, h * 0.14f),
        )
        drawCircle(
            brush =
                Brush.radialGradient(
                    colors = listOf(Color(0xFFD65CB8).copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(w * 0.45f, h * 0.70f),
                    radius = w * 0.48f,
                ),
            radius = w * 0.48f,
            center = Offset(w * 0.45f, h * 0.70f),
        )
        drawCircle(
            brush =
                Brush.radialGradient(
                    colors = listOf(Color(0xFF34C8D8).copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(w * 0.86f, h * 0.48f),
                    radius = w * 0.46f,
                ),
            radius = w * 0.46f,
            center = Offset(w * 0.86f, h * 0.48f),
        )
    }
}

@Composable
private fun DiscoverSectionHeading(title: String) {
    Text(
        text = title,
        color = Color.White,
        style =
            PicoTheme.typography.headlineMedium.copy(
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                shadow = discoverPillShadow,
            ),
    )
}

@Composable
private fun DiscoverFrostedPill(
    title: String,
    icon: ImageVector,
    height: Dp,
    cornerRadius: Dp,
    iconSize: Dp,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val group = remember { SpatialHoverEffectGroup.obtain() }
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier
            .height(height)
            .spatialHoverEffectGroup(group)
            .silentClick(title, onClick)
            .spatialHoverEffect {
                animation(tween(durationMillis = 155, easing = FastOutSlowInEasing)) {
                    scale(if (it.isActive) 1.038f else 1f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Crystal-clear translucent frosted glass with crisp top specular rim
        Box(
            Modifier.matchParentSize()
                .clip(shape)
                .background(discoverPillGlass)
                .border(0.9.dp, discoverPillSpecularRim, shape)
        )
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect {
                    animation(tween(durationMillis = 145, easing = FastOutSlowInEasing)) {
                        alpha(if (it.isActive) 1f else 0f)
                    }
                }
                .clip(shape)
                .background(discoverPillGlassHover)
                .border(1.4.dp, Color.White.copy(alpha = 0.72f), shape)
        )
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Glyph(icon, color = Color.White, size = iconSize)
            Text(
                text = title,
                color = Color.White,
                style =
                    PicoTheme.typography.titleLarge.copy(
                        fontSize = fontSize,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.15).sp,
                        shadow = discoverPillShadow,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DiscoverMacaronTile(
    title: String,
    icon: ImageVector,
    colors: BiliDiscoverColorIcons.PastelTileColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val group = remember { SpatialHoverEffectGroup.obtain() }
    val shape = RoundedCornerShape(22.dp)
    val baseBrush =
        remember(colors) {
            Brush.linearGradient(
                0.0f to colors.topLeft.copy(alpha = 0.86f),
                1.0f to colors.bottomRight.copy(alpha = 0.78f),
            )
        }
    Box(
        modifier
            .height(148.dp)
            .spatialHoverEffectGroup(group)
            .silentClick(title, onClick)
            .spatialHoverEffect {
                animation(tween(durationMillis = 160, easing = FastOutSlowInEasing)) {
                    scale(if (it.isActive) 1.045f else 1f)
                }
            },
    ) {
        // Pure, crystal-clear translucent colored glass surface (zero grey haze)
        Box(
            Modifier.matchParentSize()
                .clip(shape)
                .background(baseBrush)
                .background(discoverTileSheen)
                .border(0.95.dp, discoverTileSpecularRim, shape)
        )
        // Hover luminous lift
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect {
                    animation(tween(durationMillis = 145, easing = FastOutSlowInEasing)) {
                        alpha(if (it.isActive) 1f else 0f)
                    }
                }
                .clip(shape)
                .background(Color.White.copy(alpha = 0.14f))
                .border(1.6.dp, Color.White.copy(alpha = 0.78f), shape)
        )
        // Direct multi-color illustrated icon at top-left (no box-in-a-box squircle, no monochrome wireframe)
        Image(
            imageVector = icon,
            contentDescription = null,
            modifier =
                Modifier.align(Alignment.TopStart)
                    .padding(start = 22.dp, top = 20.dp)
                    .size(46.dp),
        )
        // Large bold pure-white editorial title at bottom-right
        Text(
            text = title,
            color = Color.White,
            style =
                PicoTheme.typography.headlineMedium.copy(
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    shadow = discoverLabelShadow,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 18.dp),
        )
    }
}
