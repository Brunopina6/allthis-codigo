package com.allthis.ios.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.HomeLayout

/** Acabado del cristal: redondeado o tallado en facetas (Diamante). */
enum class GlassCut { ROUND, FACETED }

/** Mancha de luz del fondo: centro y radio en fracciones del ancho de la pantalla. */
@Immutable
data class GlassGlow(val x: Float, val y: Float, val radius: Float, val color: Color)

/**
 * Lo que un tema de cristal añade a [AppTheme]: el fondo con luces y el arcoíris, el cristal de las tarjetas, el borde
 * iridiscente, el corte (redondo o facetado) y los colores del nombre «AllThis». Solo es aspecto: no toca datos ni pantallas.
 */
@Immutable
data class GlassSpec(
    /** Degradado del fondo, de arriba abajo. */
    val background: List<Color>,
    val glows: List<GlassGlow> = emptyList(),
    /** Franja de arcoíris en diagonal (null: sin ella) y su opacidad. */
    val rainbow: List<Color>? = null,
    val rainbowAlpha: Float = 0f,
    /** Remolinos irisados (Ónix). */
    val swirls: Boolean = false,
    /** Cristal de las tarjetas: arriba y abajo. */
    val cardTop: Color,
    val cardBottom: Color,
    /** Borde iridiscente de tarjetas, cápsula y barra. */
    val rim: List<Color>,
    val cut: GlassCut = GlassCut.ROUND,
    /** Colores del nombre «AllThis» de la cabecera. */
    val name: List<Color>,
    /** Líquido irisado en la cápsula (las referencias 2, 3, 4, 5 y 6). */
    val iridescentLiquid: Boolean = false,
    /** Relleno de las barras de los eventos con el color de siempre (en las referencias, arcoíris de cada tema). */
    val bar: List<Color> = emptyList(),
    /** Grosor del borde de las tarjetas, en dp: cada tema el suyo. */
    val rimWidth: Float = 1.2f,
)

/**
 * Los ocho temas de cristal de Bruno (referencias del 17-dic, en su orden). Solo existen en el iPhone: Android y sus copias no
 * los conocen (si una copia del iPhone llega a Android, allí se ve el Clásico, como con cualquier tema desconocido).
 *
 * Los cinco oscuros (1, 3, 5, 6 y 7) los pidió el propietario en este encargo; la referencia 3 está autorizada expresamente.
 * Todos usan la distribución de la referencia (Inicio, Agenda, +, Módulos, Estadísticas y Perfil), que es la de Esmeralda.
 */
object GlassThemes {
    private val Rainbow = listOf(Color(0xFFFF6B9A), Color(0xFFFFB36B), Color(0xFFFFF07A), Color(0xFF7BF1A8), Color(0xFF6EC8FF), Color(0xFFB08CFF))
    private val Pearl = listOf(Color(0xFFFFFFFF), Color(0xFFF7C9E4), Color(0xFFC8E6FF), Color(0xFFD5F7E6), Color(0xFFFFF1C9), Color(0xFFFFFFFF))
    private val Neon = listOf(Color(0xFFFF5FCB), Color(0xFFFFC85C), Color(0xFF6CF59B), Color(0xFF4FD8FF), Color(0xFF9B7BFF), Color(0xFFFF5FCB))
    private val Ocean = listOf(Color(0xFF7FD8FF), Color(0xFF3FA4F0), Color(0xFF8EF0E6), Color(0xFF5B7CFF), Color(0xFF7FD8FF))
    private val Silver = listOf(Color(0xFFF2F2F8), Color(0xFF8E8EA6), Color(0xFFF1CCFF), Color(0xFFB8F0FF), Color(0xFFF2F2F8))
    private val Nebulae = listOf(Color(0xFFC9B6FF), Color(0xFF9FE8D8), Color(0xFFFFC6E6), Color(0xFFA7C8FF), Color(0xFFC9B6FF))
    private val Candy = listOf(Color(0xFFF2A6C8), Color(0xFFFFD99A), Color(0xFFA6E3CF), Color(0xFFA9C7F2), Color(0xFFF2A6C8))
    private val Boreal = listOf(Color(0xFF4BE0B0), Color(0xFF6EC8FF), Color(0xFFB08CFF), Color(0xFFFF9AC2), Color(0xFF4BE0B0))
    private val Shell = listOf(Color(0xFFF59BC9), Color(0xFF9FCBF5), Color(0xFF9BE8C8), Color(0xFFFFDD99))
    private val Ice = listOf(Color(0xFF8CC4EA), Color(0xFFC6A8EE), Color(0xFF8ED9C6), Color(0xFFE8F4FF))
    private val Crystal = listOf(Color(0xFFFFFFFF), Color(0xFFBFD7EA), Color(0xFFF6D3E8), Color(0xFFCDEFF0), Color(0xFFFFFFFF))

    private val dark = AppThemes.Neon
    private val light = AppThemes.Blue

    val Aurora = dark.copy(
        key = "glass-aurora", name = "Aurora", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFF0C171D), backgroundAlt = Color(0xFF171628), surface = Color(0xFF1B2330), surfaceSubtle = Color(0xFF232C3B),
        outline = Color(0xFF2F3B4D), outlineStrong = Color(0xFF44536B),
        accent = Color(0xFF22C38E), accentDark = Color(0xFF6FE0BC), accentDeep = Color(0xFFD2F7EA), accentLight = Color(0xFF1C4A3D),
        accentContainer = Color(0xFF173A31), accentTop = Color(0xFF5BE3B4), onAccent = Color(0xFF04241A),
        ink = Color(0xFFF2F6FA), inkSoft = Color(0xFFC3CDD8), inkMuted = Color(0xFF8E9AAA), heading = Color(0xFFFFFFFF),
        liquidTop = Color(0xFF8FDCE6), liquidBottom = Color(0xFF2B5874), highlight = Color(0xFF22C38E), liquidGlow = Color(0xFFBDF4FF),
    )

    val Perla = light.copy(
        key = "glass-perla", name = "Perla", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFFF5F5F9), backgroundAlt = Color(0xFFEEF2F6), surface = Color(0xFFFFFFFF), surfaceSubtle = Color(0xFFF3F5F9),
        outline = Color(0xFFE2E6EE), outlineStrong = Color(0xFFCCD3E0),
        accent = Color(0xFF1A7A6A), accentDark = Color(0xFF15665A), accentDeep = Color(0xFF0D3F37), accentLight = Color(0xFFD3EFE9),
        accentContainer = Color(0xFFE4F5F1), accentTop = Color(0xFF3FB39E), onAccent = Color.White,
        ink = Color(0xFF14202B), inkSoft = Color(0xFF4D5966), inkMuted = Color(0xFF7D8794), heading = Color(0xFF14202B),
        liquidTop = Color(0xFFD6ECFF), liquidBottom = Color(0xFFB9A8F0), highlight = Color(0xFF3FB39E), shadow = Color(0xFF5A6478),
    )

    val Prisma = dark.copy(
        key = "glass-prisma", name = "Prisma", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFF07070B), backgroundAlt = Color(0xFF0C0C12), surface = Color(0xFF16161E), surfaceSubtle = Color(0xFF1D1D27),
        outline = Color(0xFF2A2A38), outlineStrong = Color(0xFF3C3C50),
        accent = Color(0xFF5BC8E8), accentDark = Color(0xFF8FDBF2), accentDeep = Color(0xFFD9F4FC), accentLight = Color(0xFF173947),
        accentContainer = Color(0xFF122E3A), accentTop = Color(0xFF9BE6FF), onAccent = Color(0xFF04202B),
        ink = Color(0xFFF4F4F8), inkSoft = Color(0xFFC4C4D0), inkMuted = Color(0xFF8D8D9E), heading = Color(0xFFFFFFFF),
        liquidTop = Color(0xFF7FD6FF), liquidBottom = Color(0xFF3A2A7A), highlight = Color(0xFFFF5FCB), liquidGlow = Color(0xFFE5C8FF),
    )

    val Diamante = light.copy(
        key = "glass-diamante", name = "Diamante", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFFEAEFF4), backgroundAlt = Color(0xFFDCE4EC), surface = Color(0xFFF8FAFC), surfaceSubtle = Color(0xFFEFF3F7),
        outline = Color(0xFFD6DEE7), outlineStrong = Color(0xFFBAC6D3),
        accent = Color(0xFF237386), accentDark = Color(0xFF1B5D6D), accentDeep = Color(0xFF0E3540), accentLight = Color(0xFFD2E8EE),
        accentContainer = Color(0xFFE2F0F3), accentTop = Color(0xFF4A9BAE), onAccent = Color.White,
        ink = Color(0xFF13202C), inkSoft = Color(0xFF4A5868), inkMuted = Color(0xFF7A8796), heading = Color(0xFF13202C),
        liquidTop = Color(0xFFCDEBF5), liquidBottom = Color(0xFF4F7D99), highlight = Color(0xFF7FC4D6), shadow = Color(0xFF51606F),
    )

    val Onix = dark.copy(
        key = "glass-onix", name = "Ónix", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFF060608), backgroundAlt = Color(0xFF0E0E12), surface = Color(0xFF1A1A1F), surfaceSubtle = Color(0xFF222228),
        outline = Color(0xFF2E2E36), outlineStrong = Color(0xFF44444F),
        accent = Color(0xFFDCDEE8), accentDark = Color(0xFFF0F1F6), accentDeep = Color(0xFFFFFFFF), accentLight = Color(0xFF34343E),
        accentContainer = Color(0xFF2A2A33), accentTop = Color(0xFFFFFFFF), onAccent = Color(0xFF121216),
        ink = Color(0xFFF3F3F6), inkSoft = Color(0xFFC6C6CF), inkMuted = Color(0xFF8E8E9A), heading = Color(0xFFFFFFFF),
        liquidTop = Color(0xFFBFC4D6), liquidBottom = Color(0xFF3B3B4A), highlight = Color(0xFFDCDEE8), liquidGlow = Color(0xFFFFFFFF),
    )

    val Oceano = dark.copy(
        key = "glass-oceano", name = "Océano", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFF0A1322), backgroundAlt = Color(0xFF0E1A2D), surface = Color(0xFF172338), surfaceSubtle = Color(0xFF1E2B42),
        outline = Color(0xFF2A3A55), outlineStrong = Color(0xFF3D5276),
        accent = Color(0xFF5BB8F0), accentDark = Color(0xFF8DCFF6), accentDeep = Color(0xFFD7EEFC), accentLight = Color(0xFF173A55),
        accentContainer = Color(0xFF132F46), accentTop = Color(0xFF8FD3FF), onAccent = Color(0xFF041E30),
        ink = Color(0xFFF1F6FC), inkSoft = Color(0xFFC0CCDC), inkMuted = Color(0xFF8796AC), heading = Color(0xFFFFFFFF),
        liquidTop = Color(0xFFA9C8FF), liquidBottom = Color(0xFF3B3F8F), highlight = Color(0xFF5BB8F0), liquidGlow = Color(0xFFD6E4FF),
    )

    val Nebula = dark.copy(
        key = "glass-nebula", name = "Nébula", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFF15142A), backgroundAlt = Color(0xFF0E2026), surface = Color(0xFF1C2232), surfaceSubtle = Color(0xFF242B3D),
        outline = Color(0xFF313A50), outlineStrong = Color(0xFF465272),
        accent = Color(0xFF5FD3B0), accentDark = Color(0xFF8FE3C9), accentDeep = Color(0xFFD7F6EC), accentLight = Color(0xFF1C4A40),
        accentContainer = Color(0xFF173B34), accentTop = Color(0xFF8FF0D2), onAccent = Color(0xFF052A20),
        ink = Color(0xFFF0F2F8), inkSoft = Color(0xFFC3C8D6), inkMuted = Color(0xFF8B92A6), heading = Color(0xFFEDE8FA),
        liquidTop = Color(0xFFB79CFF), liquidBottom = Color(0xFF2C6E78), highlight = Color(0xFF5FD3B0), liquidGlow = Color(0xFFD9CCFF),
    )

    val Pastel = light.copy(
        key = "glass-pastel", name = "Pastel", layout = HomeLayout.EMERALD, tagline = "Tu vida, bien organizada.",
        background = Color(0xFFE8DEF6), backgroundAlt = Color(0xFFD8F0EE), surface = Color(0xFFFFFFFF), surfaceSubtle = Color(0xFFF6F2FB),
        outline = Color(0xFFE3DBEF), outlineStrong = Color(0xFFCFC3E2),
        accent = Color(0xFF2B6B6B), accentDark = Color(0xFF215353), accentDeep = Color(0xFF123232), accentLight = Color(0xFFD3EAEA),
        accentContainer = Color(0xFFE3F2F1), accentTop = Color(0xFF4F9494), onAccent = Color.White,
        ink = Color(0xFF231A40), inkSoft = Color(0xFF524A6A), inkMuted = Color(0xFF7F7894), heading = Color(0xFF231A40),
        liquidTop = Color(0xFFF6E3F0), liquidBottom = Color(0xFFB7E3DE), highlight = Color(0xFFE9A9C9), shadow = Color(0xFF6B5E86),
    )

    /** En el orden de las referencias. */
    val all: List<AppTheme> = listOf(Aurora, Perla, Prisma, Diamante, Onix, Oceano, Nebula, Pastel)

    private val specs: Map<String, GlassSpec> = mapOf(
        Aurora.key to GlassSpec(
            background = listOf(Color(0xFF0B1B20), Color(0xFF131A2B), Color(0xFF1B1630)),
            glows = listOf(GlassGlow(0.05f, 0.2f, 0.9f, Color(0xFF1E8C7A).copy(alpha = 0.35f)), GlassGlow(0.0f, 0.55f, 0.7f, Color(0xFF8A3D9E).copy(alpha = 0.28f)),
                GlassGlow(1.0f, 0.3f, 0.7f, Color(0xFF3B8F5A).copy(alpha = 0.25f))),
            rainbow = Rainbow, rainbowAlpha = 0.16f,
            cardTop = Color.White.copy(alpha = 0.09f), cardBottom = Color.White.copy(alpha = 0.04f),
            rim = Boreal.map { it.copy(alpha = 0.6f) }, name = listOf(Color(0xFF4BE0B0), Color(0xFF2FB7C9)), bar = Rainbow, rimWidth = 1.2f,
        ),
        Perla.key to GlassSpec(
            background = listOf(Color(0xFFF7F6FB), Color(0xFFEFF2F7), Color(0xFFF5EFF6)),
            glows = listOf(GlassGlow(1.0f, 0.15f, 0.8f, Color(0xFFFFD6E8).copy(alpha = 0.55f)), GlassGlow(0.0f, 0.7f, 0.8f, Color(0xFFD3ECFF).copy(alpha = 0.6f))),
            rainbow = Rainbow, rainbowAlpha = 0.22f,
            cardTop = Color.White.copy(alpha = 0.82f), cardBottom = Color.White.copy(alpha = 0.62f),
            rim = Pearl.map { it.copy(alpha = 0.95f) }, name = listOf(Color(0xFF2C9C8C), Color(0xFF1C6A73)), iridescentLiquid = true, bar = Shell, rimWidth = 1.6f,
        ),
        Prisma.key to GlassSpec(
            background = listOf(Color(0xFF09090E), Color(0xFF07070B), Color(0xFF0A0A10)),
            glows = listOf(GlassGlow(0.95f, 0.02f, 0.55f, Color(0xFF7B5CFF).copy(alpha = 0.30f)), GlassGlow(0.8f, 0.1f, 0.35f, Color(0xFFFF5FCB).copy(alpha = 0.18f))),
            cardTop = Color.White.copy(alpha = 0.06f), cardBottom = Color.White.copy(alpha = 0.02f),
            rim = Neon.map { it.copy(alpha = 0.9f) }, name = Neon, iridescentLiquid = true, bar = Neon, rimWidth = 1.5f,
        ),
        Diamante.key to GlassSpec(
            background = listOf(Color(0xFFEDF1F5), Color(0xFFE2E9EF), Color(0xFFD8E1E9)),
            glows = listOf(GlassGlow(0.0f, 0.3f, 0.7f, Color.White.copy(alpha = 0.6f))),
            rainbow = Rainbow, rainbowAlpha = 0.18f,
            cardTop = Color.White.copy(alpha = 0.72f), cardBottom = Color.White.copy(alpha = 0.5f),
            rim = Crystal, cut = GlassCut.FACETED, name = listOf(Color(0xFF7FB6DA), Color(0xFFB59BE0), Color(0xFF86CDBB)), iridescentLiquid = true, bar = Ice, rimWidth = 1.8f,
        ),
        Onix.key to GlassSpec(
            background = listOf(Color(0xFF09090C), Color(0xFF050507), Color(0xFF0B0B0F)),
            swirls = true,
            cardTop = Color.White.copy(alpha = 0.08f), cardBottom = Color.White.copy(alpha = 0.03f),
            rim = Silver.map { it.copy(alpha = 0.55f) }, name = Neon, iridescentLiquid = true, bar = Neon, rimWidth = 1.0f,
        ),
        Oceano.key to GlassSpec(
            background = listOf(Color(0xFF0B1528), Color(0xFF0A1322), Color(0xFF0D1A2E)),
            glows = listOf(GlassGlow(0.5f, 0.45f, 0.9f, Color(0xFF1B3A6B).copy(alpha = 0.35f))),
            cardTop = Color.White.copy(alpha = 0.07f), cardBottom = Color.White.copy(alpha = 0.03f),
            rim = Ocean.map { it.copy(alpha = 0.7f) }, name = Neon, iridescentLiquid = true, bar = Ocean, rimWidth = 1.3f,
        ),
        Nebula.key to GlassSpec(
            background = listOf(Color(0xFF1A1530), Color(0xFF111A26), Color(0xFF0E2A27)),
            glows = listOf(GlassGlow(0.0f, 0.65f, 0.8f, Color(0xFF6A3FA0).copy(alpha = 0.35f)), GlassGlow(1.0f, 0.95f, 0.8f, Color(0xFF1F8C74).copy(alpha = 0.35f))),
            cardTop = Color.White.copy(alpha = 0.08f), cardBottom = Color.White.copy(alpha = 0.03f),
            rim = Nebulae.map { it.copy(alpha = 0.6f) }, name = listOf(Color(0xFFD8CCFF), Color(0xFF9FE8D8), Color(0xFFFFD6EC)), bar = Nebulae, rimWidth = 1.1f,
        ),
        Pastel.key to GlassSpec(
            background = listOf(Color(0xFFE6DCF6), Color(0xFFF4E6EC), Color(0xFFD6EFEC)),
            glows = listOf(GlassGlow(1.0f, 0.2f, 0.8f, Color(0xFFCDEBF2).copy(alpha = 0.7f)), GlassGlow(0.0f, 0.8f, 0.8f, Color(0xFFFFE2D2).copy(alpha = 0.6f))),
            cardTop = Color.White.copy(alpha = 0.66f), cardBottom = Color.White.copy(alpha = 0.46f),
            rim = Candy.map { it.copy(alpha = 0.9f) }, name = listOf(Color(0xFFF2B8D2), Color(0xFFB9D8F2), Color(0xFFBFEBDD)), bar = Candy, rimWidth = 1.4f,
        ),
    )

    fun spec(key: String?): GlassSpec? = specs[key]

    fun isGlass(key: String?): Boolean = key in specs
}

/** Temas del iPhone: los de cristal, Perla naranja (29-dic) y los de siempre. Son los de Android, menos Esmeralda, que aquí va en menta ([FinishThemes]). */
object IosThemes {
    private val usual = AppThemes.all.map { if (it.key == FinishThemes.Mint.key) FinishThemes.Mint else it }
    val all: List<AppTheme> = GlassThemes.all + FinishThemes.Pearl + usual

    /** Un tema guardado que ya no existe se ve como el Clásico, igual que en Android: nunca se borra la preferencia. */
    fun byKey(key: String?): AppTheme = all.firstOrNull { it.key == key } ?: AppThemes.byKey(key)

    fun isKnown(key: String?): Boolean = all.any { it.key == key }
}
