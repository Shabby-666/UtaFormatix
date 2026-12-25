package ui

import core.external.JsZip
import core.external.JsZipOption
import core.external.saveAs
import core.model.ExportNotification
import core.model.ExportResult
import core.model.Format
import core.util.runCatchingCancellable
import csstype.ClassName
import csstype.px
import emotion.react.css
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import mui.icons.material.Refresh
import mui.icons.material.SaveAlt
import mui.material.Alert
import mui.material.AlertColor
import mui.material.Button
import mui.material.ButtonColor
import mui.material.ButtonVariant
import mui.material.IconButton
import mui.material.IconButtonColor
import mui.material.Tooltip
import org.w3c.files.Blob
import react.ChildrenBuilder
import react.Props
import react.ReactNode
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import react.useState
import ui.common.DialogErrorState
import ui.common.ProgressProps
import ui.common.errorDialog
import ui.common.pageHeader
import ui.common.progress
import ui.common.scopedFC
import ui.common.sectionHeader
import ui.strings.Strings
import ui.strings.string

private const val MAX_NOTIFICATIONS = 20

val Exporter =
    scopedFC<ExporterProps> { props, scope ->
        var progress by useState(ProgressProps.Initial)
        var dialogError by useState(DialogErrorState())
        pageHeader(
            titleKey = Strings.ExporterTitleSuccess,
            subtitle = string(Strings.ExportSuccessSubtitle),
        )
        buildExportActions(props, scope, setProgress = { progress = it }, onDialogError = { dialogError = it })
        buildExportInfo(props)
        buildFileList(props)
        progress(progress)
        errorDialog(
            state = dialogError,
            close = { dialogError = dialogError.copy(isShowing = false) },
        )
    }

private fun ChildrenBuilder.buildExportActions(
    props: ExporterProps,
    scope: CoroutineScope,
    setProgress: (ProgressProps) -> Unit,
    onDialogError: (DialogErrorState) -> Unit,
) {
    div {
        className = ClassName("uf-bottom-actions")
        div {
            Button {
                variant = ButtonVariant.contained
                color = ButtonColor.secondary
                onClick = { download(props, scope, setProgress, onDialogError) }
                SaveAlt()
                span {
                    css { marginLeft = 8.px }
                    +string(Strings.ExportButton)
                }
            }
            Button {
                variant = ButtonVariant.outlined
                color = ButtonColor.inherit
                onClick = { props.onRestart() }
                Refresh()
                span {
                    css { marginLeft = 8.px }
                    +string(Strings.RestartButton)
                }
            }
        }
    }
}

private fun ChildrenBuilder.buildFileList(props: ExporterProps) {
    div {
        className = ClassName("uf-section")
        sectionHeader(
            title = string(Strings.ExportFilesLabel),
            count = props.results.size.toString(),
        )
        props.results.forEach { result ->
            div {
                className = ClassName("uf-file-row")
                div {
                    className = ClassName("uf-file-info")
                    div {
                        className = ClassName("uf-file-name")
                        +result.fileName
                    }
                    div {
                        className = ClassName("uf-file-meta")
                        +".${result.fileName.substringAfterLast(".").lowercase()} · ${props.format.displayName}"
                    }
                }
                Tooltip {
                    title = ReactNode(string(Strings.DownloadFileTooltip))
                    IconButton {
                        color = IconButtonColor.inherit
                        onClick = { saveAs(result.blob, result.fileName) }
                        SaveAlt()
                    }
                }
            }
        }
    }
}

private fun ChildrenBuilder.buildExportInfo(props: ExporterProps) {
    val notifications =
        props.results.flatMap { result ->
            result.notifications.map { result.fileName to it }
        }
    if (notifications.isEmpty()) return

    div {
        className = ClassName("uf-section")
        Alert {
            severity = AlertColor.warning
            notifications
                .take(MAX_NOTIFICATIONS)
                .map {
                    if (props.results.size > 1) {
                        val (fileName, notification) = it
                        "($fileName) ${notification.text}"
                    } else {
                        it.second.text
                    }
                }.forEach {
                    div { +it }
                }
            if (notifications.size > MAX_NOTIFICATIONS) {
                div { +"..." }
            }
        }
    }
}

private fun download(
    props: ExporterProps,
    scope: CoroutineScope,
    setProgress: (ProgressProps) -> Unit,
    onDialogError: (DialogErrorState) -> Unit,
) {
    if (props.results.size == 1) {
        val result = props.results.first()
        saveAs(result.blob, result.fileName)
    } else {
        setProgress(ProgressProps(isShowing = true))
        scope.launch {
            runCatchingCancellable {
                val zip = JsZip()
                props.results.forEach { result ->
                    zip.file(result.fileName, result.blob)
                }
                val option = JsZipOption().also { it.type = "blob" }
                val blob = zip.generateAsync(option).await() as Blob
                saveAs(blob, props.results.first().fileName + "_all.zip")
                setProgress(ProgressProps.Initial)
            }.onFailure { t ->
                console.log(t)
                setProgress(ProgressProps.Initial)
                onDialogError(
                    DialogErrorState(
                        isShowing = true,
                        title = string(Strings.ProcessErrorDialogTitle),
                        message = t.stackTraceToString(),
                    ),
                )
            }
        }
    }
}

private val ExportNotification.text: String
    get() =
        string(
            when (this) {
                ExportNotification.PhonemeResetRequiredVSQ -> Strings.ExportNotificationPhonemeResetRequiredVSQ
                ExportNotification.PhonemeResetRequiredV4 -> Strings.ExportNotificationPhonemeResetRequiredV4
                ExportNotification.PhonemeResetRequiredV5 -> Strings.ExportNotificationPhonemeResetRequiredV5
                ExportNotification.PhonemeResetRequiredV7 -> Strings.ExportNotificationPhonemeResetRequiredV7
                ExportNotification.TimeSignatureIgnored -> Strings.ExportNotificationTimeSignatureIgnored
                ExportNotification.PitchDataExported -> Strings.ExportNotificationPitchDataExported
                ExportNotification.DataOverLengthLimitIgnored -> Strings.ExportNotificationDataOverLengthLimitIgnored
            },
        )

external interface ExporterProps : Props {
    var format: Format
    var results: List<ExportResult>
    var onRestart: () -> Unit
}
