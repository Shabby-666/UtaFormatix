package ui

import core.model.Format
import core.model.ImportWarning
import core.model.Project
import csstype.ClassName
import kotlinx.browser.window
import kotlinx.js.jso
import mui.icons.material.Search
import mui.material.Alert
import mui.material.AlertColor
import mui.material.AlertTitle
import mui.material.FormControlVariant
import mui.material.InputAdornment
import mui.material.InputAdornmentPosition
import mui.material.Size
import mui.material.StandardTextFieldProps
import mui.material.TextField
import mui.material.Typography
import mui.material.styles.TypographyVariant
import react.ChildrenBuilder
import react.FC
import react.Props
import react.create
import react.dom.aria.AriaRole
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import react.useState
import ui.common.formatIcon
import ui.common.pageHeader
import ui.common.sectionHeader
import ui.strings.Strings
import ui.strings.string

private const val MAX_WARNINGS = 20

val OutputFormatSelector =
    FC<OutputFormatSelectorProps> { props ->
        var query by useState("")
        pageHeader(
            titleKey = Strings.SelectOutputFormatCaption,
            subtitle = string(Strings.ImportedProjectsLabel, "count" to props.projects.size.toString()),
        )
        buildImportWarnings(props)
        buildFormatList(props, query) { query = it }
    }

private fun ChildrenBuilder.buildImportWarnings(props: OutputFormatSelectorProps) {
    val importWarnings =
        props.projects.flatMap { project: Project ->
            project.importWarnings.map { project.inputFiles[0].name to it }
        }
    if (importWarnings.isEmpty()) return
    val multipleMode = props.projects.size > 1

    div {
        className = ClassName("uf-section")
        Alert {
            severity = AlertColor.warning
            AlertTitle { +string(Strings.ImportWarningTitle) }
            importWarnings
                .take(MAX_WARNINGS)
                .map {
                    if (multipleMode) {
                        val (fileName, warning) = it
                        "($fileName) ${warning.text}"
                    } else {
                        it.second.text
                    }
                }.forEach {
                    div { +it }
                }
            if (importWarnings.size > MAX_WARNINGS) {
                div { +"..." }
            }
        }
    }
}

private fun ChildrenBuilder.buildFormatList(
    props: OutputFormatSelectorProps,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val keyword = query.trim().lowercase()
    val filtered =
        props.formats.filter { format ->
            keyword.isEmpty() ||
                format.displayName.lowercase().contains(keyword) ||
                format.extension.lowercase().contains(keyword) ||
                format.otherExtensions.any { it.lowercase().contains(keyword) } ||
                format.description
                    .orEmpty()
                    .lowercase()
                    .contains(keyword)
        }

    div {
        className = ClassName("uf-section")
        sectionHeader(
            title = string(Strings.SupportedFormatsLabel),
            count = "${filtered.size} / ${props.formats.size}",
        )
        div {
            className = ClassName("uf-search")
            TextField {
                value = query
                placeholder = string(Strings.SearchFormatsPlaceholder)
                variant = FormControlVariant.outlined
                size = Size.small
                fullWidth = true
                (this.unsafeCast<StandardTextFieldProps>()).InputProps =
                    jso {
                        startAdornment =
                            InputAdornment.create {
                                position = InputAdornmentPosition.start
                                Search()
                            }
                    }
                (this.unsafeCast<StandardTextFieldProps>()).onChange = { event ->
                    onQueryChange(event.target.asDynamic().value as String)
                }
            }
        }
        if (filtered.isEmpty()) {
            Typography {
                variant = TypographyVariant.body2
                +string(Strings.NoMatchingFormats)
            }
        } else {
            div {
                className = ClassName("uf-format-list")
                filtered.forEach { format ->
                    formatRow(format) {
                        window.localStorage.removeItem("currentConfigs")
                        props.onSelected(format)
                    }
                }
            }
        }
    }
}

private fun ChildrenBuilder.formatRow(
    format: Format,
    onSelected: () -> Unit,
) {
    div {
        className = ClassName("uf-format-row")
        role = AriaRole.button
        tabIndex = 0
        onClick = { onSelected() }
        onKeyDown = { event ->
            if (event.key == "Enter" || event.key == " ") onSelected()
        }
        formatIcon(format)
        div {
            className = ClassName("uf-format-row-body")
            div {
                className = ClassName("uf-format-row-name")
                +format.displayName
                span {
                    className = ClassName("uf-extension")
                    +format.extensionLabel
                }
            }
            format.description?.let { description ->
                div {
                    className = ClassName("uf-format-row-desc")
                    +description
                }
            }
        }
    }
}

private val ImportWarning.text: String
    get() =
        when (this) {
            is ImportWarning.TempoNotFound -> string(Strings.ImportWarningTempoNotFound)
            is ImportWarning.TempoIgnoredInFile ->
                string(
                    Strings.ImportWarningTempoIgnoredInFile,
                    "bpm" to tempo.bpm.toString(),
                    "tick" to tempo.tickPosition.toString(),
                    "file" to file.name,
                )
            is ImportWarning.TempoIgnoredInTrack ->
                string(
                    Strings.ImportWarningTempoIgnoredInTrack,
                    "bpm" to tempo.bpm.toString(),
                    "tick" to tempo.tickPosition.toString(),
                    "number" to (track.id + 1).toString(),
                    "name" to track.name,
                )
            is ImportWarning.TempoIgnoredInPreMeasure ->
                string(
                    Strings.ImportWarningTempoIgnoredInPreMeasure,
                    "bpm" to tempo.bpm.toString(),
                )
            is ImportWarning.DefaultTempoFixed ->
                string(
                    Strings.ImportWarningDefaultTempoFixed,
                    "bpm" to originalBpm.toString(),
                )
            is ImportWarning.TimeSignatureNotFound -> string(Strings.ImportWarningTimeSignatureNotFound)
            is ImportWarning.TimeSignatureIgnoredInTrack ->
                string(
                    Strings.ImportWarningTimeSignatureIgnoredInTrack,
                    "timeSignature" to timeSignature.displayValue,
                    "measure" to timeSignature.measurePosition.toString(),
                    "number" to (track.id + 1).toString(),
                    "name" to track.name,
                )
            is ImportWarning.TimeSignatureIgnoredInPreMeasure ->
                string(
                    Strings.ImportWarningTimeSignatureIgnoredInPreMeasure,
                    "timeSignature" to timeSignature.displayValue,
                )
            is ImportWarning.IncompatibleFormatSerializationVersion ->
                string(
                    Strings.ImportWarningIncompatibleFormatSerializationVersion,
                    "dataVersion" to dataVersion,
                    "currentVersion" to currentVersion,
                )
        }

external interface OutputFormatSelectorProps : Props {
    var projects: List<Project>
    var formats: List<Format>
    var onSelected: (Format) -> Unit
}
