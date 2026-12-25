package ui

import kotlinx.browser.document
import kotlinx.browser.window
import mui.material.styles.Theme
import mui.material.styles.ThemeOptions
import mui.material.styles.createTheme
import org.w3c.dom.HTMLElement

private const val THEME_STORAGE_KEY = "uf_theme_mode"

enum class ThemeMode {
    DARK,
    LIGHT,
    ;

    val paletteName: String get() = name.lowercase()
}

data class ThemeColors(
    val canvas: String,
    val surface: String,
    val raised: String,
    val border: String,
    val borderStrong: String,
    val textPrimary: String,
    val textSecondary: String,
    val textMuted: String,
    val primary: String,
    val primaryLight: String,
    val primaryDark: String,
    val primaryContrast: String,
    val secondary: String,
    val secondaryLight: String,
    val secondaryDark: String,
    val secondaryContrast: String,
    val accentText: String,
    val appBar: String,
)

private val darkColors =
    ThemeColors(
        canvas = "#303030",
        surface = "#3b3b3b",
        raised = "#424242",
        border = "rgba(255, 255, 255, 0.10)",
        borderStrong = "rgba(255, 255, 255, 0.18)",
        textPrimary = "#f5f5f5",
        textSecondary = "#d0d0d0",
        textMuted = "#a0a0a0",
        primary = "#3b3b3b",
        primaryLight = "#757575",
        primaryDark = "#212121",
        primaryContrast = "#e8e8e8",
        secondary = "#f48fb1",
        secondaryLight = "#f0afc5",
        secondaryDark = "#c56b8d",
        secondaryContrast = "#2b1c22",
        accentText = "#f48fb1",
        appBar = "#3b3b3b",
    )

private val lightColors =
    ThemeColors(
        canvas = "#f5f5f5",
        surface = "#ffffff",
        raised = "#eeeeee",
        border = "rgba(0, 0, 0, 0.10)",
        borderStrong = "rgba(0, 0, 0, 0.18)",
        textPrimary = "#212121",
        textSecondary = "#4a4a4a",
        textMuted = "#737373",
        primary = "#e0e0e0",
        primaryLight = "#eeeeee",
        primaryDark = "#bdbdbd",
        primaryContrast = "#303030",
        secondary = "#f48fb1",
        secondaryLight = "#f7b3ca",
        secondaryDark = "#ad4a72",
        secondaryContrast = "#2b1c22",
        accentText = "#ad4a72",
        appBar = "#e0e0e0",
    )

fun themeColors(mode: ThemeMode): ThemeColors = if (mode == ThemeMode.DARK) darkColors else lightColors

fun loadThemeMode(): ThemeMode =
    runCatching {
        if (window.localStorage.getItem(THEME_STORAGE_KEY) == "light") ThemeMode.LIGHT else ThemeMode.DARK
    }.getOrDefault(ThemeMode.DARK)

fun saveThemeMode(mode: ThemeMode) {
    runCatching { window.localStorage.setItem(THEME_STORAGE_KEY, mode.paletteName) }
}

private var appliedMode: ThemeMode? = null

fun applyThemeTokens(mode: ThemeMode) {
    if (appliedMode == mode) return
    appliedMode = mode
    val root = document.documentElement as? HTMLElement ?: return
    root.setAttribute("data-theme", mode.paletteName)
    val c = themeColors(mode)
    val properties =
        mapOf(
            "--uf-canvas" to c.canvas,
            "--uf-surface" to c.surface,
            "--uf-raised" to c.raised,
            "--uf-border" to c.border,
            "--uf-border-strong" to c.borderStrong,
            "--uf-text-primary" to c.textPrimary,
            "--uf-text-secondary" to c.textSecondary,
            "--uf-text-muted" to c.textMuted,
            "--uf-accent" to c.secondary,
            "--uf-accent-text" to c.accentText,
            "--uf-appbar" to c.appBar,
        )
    properties.forEach { (key, value) -> root.style.setProperty(key, value) }
    document.querySelector("meta[name='theme-color']")?.asDynamic()?.setAttribute("content", c.canvas)
}

private fun style(vararg props: Pair<String, Any?>): dynamic {
    val obj: dynamic = js("({})")
    props.forEach { (key, value) -> obj[key] = value }
    return obj
}

fun createAppTheme(mode: ThemeMode): Theme {
    val c = themeColors(mode)
    val options =
        style(
            "palette" to
                style(
                    "mode" to mode.paletteName,
                    "primary" to
                        style(
                            "main" to c.primary,
                            "light" to c.primaryLight,
                            "dark" to c.primaryDark,
                            "contrastText" to c.primaryContrast,
                        ),
                    "secondary" to
                        style(
                            "main" to c.secondary,
                            "light" to c.secondaryLight,
                            "dark" to c.secondaryDark,
                            "contrastText" to c.secondaryContrast,
                        ),
                    "background" to style("default" to c.canvas, "paper" to c.surface),
                    "text" to
                        style(
                            "primary" to c.textPrimary,
                            "secondary" to c.textSecondary,
                            "disabled" to c.textMuted,
                        ),
                    "divider" to c.border,
                ),
            "shape" to style("borderRadius" to 8),
            "typography" to
                style(
                    "fontFamily" to "\"Roboto\", \"Noto Sans JP\", \"Noto Sans SC\", Arial, sans-serif",
                    "h3" to style("fontWeight" to 400, "fontSize" to "2rem", "letterSpacing" to "0"),
                    "h4" to style("fontWeight" to 500, "fontSize" to "1.5rem", "letterSpacing" to "0"),
                    "h5" to style("fontWeight" to 500, "fontSize" to "1.25rem", "letterSpacing" to "0"),
                    "h6" to style("fontWeight" to 500, "fontSize" to "1.0625rem", "letterSpacing" to "0"),
                    "subtitle1" to style("fontWeight" to 500, "letterSpacing" to "0"),
                    "subtitle2" to style("fontWeight" to 500, "letterSpacing" to "0"),
                    "body1" to style("fontSize" to "0.9375rem", "lineHeight" to 1.6),
                    "body2" to style("fontSize" to "0.875rem", "lineHeight" to 1.55),
                    "button" to style("fontWeight" to 500, "textTransform" to "none", "letterSpacing" to "0"),
                    "caption" to style("fontSize" to "0.75rem"),
                ),
            "components" to
                style(
                    "MuiCssBaseline" to
                        style(
                            "styleOverrides" to
                                style(
                                    "body" to
                                        style(
                                            "backgroundColor" to c.canvas,
                                            "color" to c.textPrimary,
                                        ),
                                ),
                        ),
                    "MuiAppBar" to
                        style(
                            "styleOverrides" to
                                style(
                                    "colorPrimary" to
                                        style(
                                            "backgroundColor" to c.appBar,
                                            "color" to c.textPrimary,
                                        ),
                                ),
                        ),
                    "MuiPaper" to
                        style(
                            "styleOverrides" to
                                style(
                                    "root" to
                                        style(
                                            "backgroundImage" to "none",
                                            "backgroundColor" to c.surface,
                                            "color" to c.textPrimary,
                                            "border" to "1px solid ${c.border}",
                                            "boxShadow" to "none",
                                        ),
                                ),
                        ),
                    "MuiButton" to
                        style(
                            "styleOverrides" to
                                style(
                                    "root" to
                                        style(
                                            "borderRadius" to "8px",
                                            "textTransform" to "none",
                                            "fontWeight" to 500,
                                            "letterSpacing" to "0",
                                            "padding" to "8px 16px",
                                            "boxShadow" to "none",
                                            "&:hover" to style("boxShadow" to "none"),
                                        ),
                                    "containedSecondary" to
                                        style(
                                            "backgroundColor" to c.secondary,
                                            "color" to c.secondaryContrast,
                                            "&:hover" to style("backgroundColor" to c.secondaryLight),
                                        ),
                                    "containedPrimary" to
                                        style(
                                            "backgroundColor" to c.primary,
                                            "color" to c.primaryContrast,
                                            "&:hover" to style("backgroundColor" to c.primaryLight),
                                        ),
                                ),
                        ),
                    "MuiSwitch" to
                        style(
                            "styleOverrides" to
                                style(
                                    "root" to style("width" to "42px", "height" to "24px", "padding" to "0"),
                                    "switchBase" to
                                        style(
                                            "padding" to "3px",
                                            "&.Mui-checked" to
                                                style(
                                                    "transform" to "translateX(18px)",
                                                    "color" to c.secondary,
                                                    "& + .MuiSwitch-track" to
                                                        style("backgroundColor" to c.secondary, "opacity" to 0.75),
                                                ),
                                        ),
                                    "thumb" to style("width" to "18px", "height" to "18px"),
                                    "track" to
                                        style(
                                            "borderRadius" to "12px",
                                            "backgroundColor" to c.textMuted,
                                            "opacity" to 0.4,
                                        ),
                                ),
                        ),
                    "MuiAlert" to
                        style(
                            "styleOverrides" to
                                style(
                                    "root" to
                                        style(
                                            "borderRadius" to "8px",
                                            "border" to "1px solid ${c.border}",
                                            "alignItems" to "flex-start",
                                            "fontSize" to "0.875rem",
                                        ),
                                ),
                        ),
                    "MuiTooltip" to
                        style(
                            "styleOverrides" to
                                style(
                                    "tooltip" to
                                        style(
                                            "backgroundColor" to c.raised,
                                            "color" to c.textPrimary,
                                            "border" to "1px solid ${c.borderStrong}",
                                            "borderRadius" to "6px",
                                            "fontSize" to "0.75rem",
                                        ),
                                ),
                        ),
                    "MuiBackdrop" to
                        style(
                            "styleOverrides" to
                                style(
                                    "root" to
                                        style(
                                            "backgroundColor" to c.canvas,
                                            "opacity" to 0.72,
                                        ),
                                ),
                        ),
                ),
        )
    return createTheme(options.unsafeCast<ThemeOptions>())
}
