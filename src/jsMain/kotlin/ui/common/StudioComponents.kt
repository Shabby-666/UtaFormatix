package ui.common

import core.model.Format
import csstype.ClassName
import mui.icons.material.DarkMode
import mui.icons.material.HelpOutline
import mui.icons.material.LightMode
import mui.icons.material.MusicNote
import mui.material.IconButton
import mui.material.Switch
import mui.material.SwitchColor
import mui.material.Tooltip
import mui.material.TooltipPlacement
import react.ChildrenBuilder
import react.ReactNode
import react.create
import react.dom.aria.AriaRole
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.img
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.span
import ui.ThemeMode
import ui.iconPath
import ui.model.Stage
import ui.strings.Strings
import ui.strings.string

fun ChildrenBuilder.themeToggle(
    mode: ThemeMode,
    onToggle: () -> Unit,
) {
    val isDark = mode == ThemeMode.DARK
    Tooltip {
        title = ReactNode(string(if (isDark) Strings.SwitchToLightModeTooltip else Strings.SwitchToDarkModeTooltip))
        IconButton {
            className = ClassName("uf-icon-btn")
            onClick = { onToggle() }
            if (isDark) LightMode() else DarkMode()
        }
    }
}

fun ChildrenBuilder.workflowStepper(
    stageIndex: Int,
    onSelectStage: ((Int) -> Unit)? = null,
) {
    if (stageIndex < 0) return
    div {
        className = ClassName("uf-stepper")
        Stage.forStepper.forEachIndexed { index, stage ->
            val isClickable = onSelectStage != null && index < stageIndex
            val stateClass =
                when {
                    index == stageIndex -> "active"
                    isClickable -> "completed clickable"
                    else -> ""
                }
            div {
                className = ClassName("uf-step $stateClass")
                if (isClickable) {
                    role = AriaRole.button
                    tabIndex = 0
                    onClick = { onSelectStage?.invoke(index) }
                    onKeyDown = { event ->
                        if (event.key == "Enter" || event.key == " ") onSelectStage?.invoke(index)
                    }
                }
                span {
                    className = ClassName("uf-step-num")
                    +"${index + 1}."
                }
                span {
                    className = ClassName("uf-step-label")
                    +stage.displayName.orEmpty()
                }
            }
        }
    }
}

fun ChildrenBuilder.pageHeader(
    titleKey: Strings,
    subtitle: String? = null,
) {
    div {
        h1 {
            className = ClassName("uf-page-title")
            +string(titleKey)
        }
        if (subtitle != null) {
            p {
                className = ClassName("uf-page-subtitle")
                +subtitle
            }
        }
    }
}

fun ChildrenBuilder.sectionHeader(
    title: String,
    count: String? = null,
    action: (ChildrenBuilder.() -> Unit)? = null,
) {
    div {
        className = ClassName("uf-section-head")
        div {
            className = ClassName("uf-section-title")
            +title
            if (count != null) {
                span {
                    className = ClassName("uf-meta")
                    +count
                }
            }
        }
        action?.invoke(this)
    }
}

fun ChildrenBuilder.formatIcon(
    format: Format,
    iconClassName: String = "",
) {
    val path = format.iconPath
    if (path != null) {
        img {
            src = path
            alt = format.displayName
            className = ClassName(iconClassName)
        }
    } else {
        MusicNote { className = ClassName(iconClassName) }
    }
}

fun ChildrenBuilder.optionRow(
    label: String,
    checked: Boolean,
    onSwitched: (Boolean) -> Unit,
    tooltip: String? = null,
) {
    div {
        className = ClassName("uf-option-row")
        div {
            className = ClassName("uf-option-label")
            +label
            if (tooltip != null) {
                Tooltip {
                    title = ReactNode(tooltip)
                    placement = TooltipPlacement.right
                    disableInteractive = false
                    HelpOutline()
                }
            }
        }
        +Switch.create {
            color = SwitchColor.secondary
            this.checked = checked
            onChange = { event, _ -> onSwitched(event.target.checked) }
        }
    }
}
