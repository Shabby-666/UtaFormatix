package ui

import APP_NAME
import APP_VERSION
import core.model.Format
import csstype.ClassName
import csstype.number
import csstype.px
import emotion.react.css
import kotlinx.browser.window
import mui.icons.material.ArrowBack
import mui.icons.material.Feedback
import mui.icons.material.LiveHelp
import mui.material.AppBar
import mui.material.AppBarColor
import mui.material.AppBarPosition
import mui.material.Button
import mui.material.ButtonColor
import mui.material.ButtonVariant
import mui.material.Container
import mui.material.CssBaseline
import mui.material.Toolbar
import mui.material.Tooltip
import mui.material.styles.ThemeProvider
import react.ChildrenBuilder
import react.FC
import react.Props
import react.ReactNode
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import react.useMemo
import react.useState
import ui.common.themeToggle
import ui.common.workflowStepper
import ui.model.StageInfo
import ui.strings.Language
import ui.strings.Strings
import ui.strings.string

val App =
    FC<Props> {
        var stageInfoStack: List<StageInfo> by useState(listOf(StageInfo.Import))

        @Suppress("ASSIGNED_BUT_NEVER_ACCESSED_VARIABLE")
        var language: Language? by useState(null)

        var themeMode by useState(loadThemeMode())
        applyThemeTokens(themeMode)
        val theme = useMemo(themeMode) { createAppTheme(themeMode) }

        fun pushStage(stageInfo: StageInfo) {
            val stack = stageInfoStack.toMutableList()
            if (stageInfoStack.last().stage == stageInfo.stage) {
                stack.removeAt(stack.lastIndex)
            }
            stack.add(stageInfo)
            stageInfoStack = stack
        }

        fun popStage() {
            stageInfoStack = stageInfoStack.dropLast(1)
        }

        fun popToStage(index: Int) {
            if (index < 0) return
            stageInfoStack = stageInfoStack.take(index + 1)
        }

        fun getStageInfo() = stageInfoStack.last()

        ThemeProvider {
            this.theme = theme
            CssBaseline {}
            div {
                className = ClassName("uf-shell")
                div {
                    className = ClassName("uf-main")
                    Container {
                        maxWidth = "lg"
                        buildAppBar(
                            themeMode = themeMode,
                            onToggleTheme = {
                                val nextMode =
                                    if (themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                                themeMode = nextMode
                                saveThemeMode(nextMode)
                            },
                            pushStage = { pushStage(it) },
                            onGoHome = { popToStage(0) },
                            onChangeLanguage = { language = it },
                        )
                        buildNavigation(
                            stageIndex = getStageInfo().stage.index,
                            canGoBack = stageInfoStack.size > 1,
                            onBack = { popStage() },
                            onSelectStage = { index -> popToStage(index) },
                        )
                        div {
                            className = ClassName("uf-content")
                            buildBody(
                                getStageInfo(),
                                pushStage = { pushStage(it) },
                                popToImport = { popToStage(0) },
                            )
                        }
                    }
                }
                CustomFooter {
                    onOpenEmbeddedPage = { urlKey -> pushStage(StageInfo.ExtraPage(urlKey)) }
                }
            }
        }
    }

private fun ChildrenBuilder.buildAppBar(
    themeMode: ThemeMode,
    onToggleTheme: () -> Unit,
    pushStage: (StageInfo) -> Unit,
    onGoHome: () -> Unit,
    onChangeLanguage: (Language) -> Unit,
) {
    AppBar {
        position = AppBarPosition.sticky
        color = AppBarColor.primary
        elevation = 0
        Toolbar {
            div {
                className = ClassName("uf-brand")
                role = react.dom.aria.AriaRole.button
                tabIndex = 0
                title = string(Strings.BackButton)
                onClick = { onGoHome() }
                onKeyDown = { event ->
                    if (event.key == "Enter" || event.key == " ") {
                        event.preventDefault()
                        onGoHome()
                    }
                }
                span {
                    className = ClassName("uf-brand-name")
                    +APP_NAME
                }
                span {
                    className = ClassName("uf-version")
                    +"v$APP_VERSION"
                }
            }
            div {
                css { flexGrow = number(1.0) }
            }
            div {
                className = ClassName("uf-actions")
                Tooltip {
                    title = ReactNode(string(Strings.FrequentlyAskedQuestionTooltip))
                    disableInteractive = true
                    Button {
                        className = ClassName("uf-icon-btn")
                        color = ButtonColor.inherit
                        onClick = { pushStage(StageInfo.ExtraPage(Strings.FaqUrl)) }
                        LiveHelp()
                    }
                }
                Tooltip {
                    title = ReactNode(string(Strings.ReportFeedbackTooltip))
                    disableInteractive = true
                    Button {
                        className = ClassName("uf-icon-btn")
                        color = ButtonColor.inherit
                        onClick = { window.open(string(Strings.ReportUrl), target = "_blank") }
                        Feedback()
                    }
                }
                themeToggle(themeMode, onToggleTheme)
                LanguageSelector {
                    this.onChangeLanguage = onChangeLanguage
                }
            }
        }
    }
}

private fun ChildrenBuilder.buildNavigation(
    stageIndex: Int,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onSelectStage: (Int) -> Unit,
) {
    if (stageIndex < 0) {
        workflowStepper(stageIndex)
        return
    }
    div {
        className = ClassName("uf-nav-row")
        workflowStepper(stageIndex, onSelectStage)
        if (canGoBack) {
            Button {
                className = ClassName("uf-prev-btn")
                color = ButtonColor.inherit
                variant = ButtonVariant.text
                onClick = { onBack() }
                ArrowBack()
                span {
                    css { marginLeft = 8.px }
                    +string(Strings.BackButton)
                }
            }
        }
    }
}

private fun ChildrenBuilder.buildBody(
    stageInfo: StageInfo,
    pushStage: (StageInfo) -> Unit,
    popToImport: () -> Unit,
) {
    when (stageInfo) {
        is StageInfo.Import ->
            Importer {
                formats = Format.importable
                onImported = { pushStage(StageInfo.SelectOutputFormat(it)) }
            }
        is StageInfo.SelectOutputFormat ->
            OutputFormatSelector {
                formats = Format.exportable
                projects = stageInfo.projects
                onSelected = { pushStage(StageInfo.Configure(stageInfo.projects, it)) }
            }
        is StageInfo.Configure ->
            ConfigurationEditor {
                projects = stageInfo.projects
                outputFormat = stageInfo.outputFormat
                onFinished = { result, format ->
                    pushStage(StageInfo.Export(result, format))
                }
            }
        is StageInfo.Export ->
            Exporter {
                format = stageInfo.outputFormat
                results = stageInfo.results
                onRestart = { popToImport() }
            }
        is StageInfo.ExtraPage ->
            EmbeddedPage {
                url = string(stageInfo.urlKey)
            }
    }
}
