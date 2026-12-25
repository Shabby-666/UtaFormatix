package ui

import core.exception.UnsupportedFileFormatError
import core.exception.UnsupportedLegacyPpsfError
import core.io.ImportParamsJson
import core.model.Format
import core.model.ImportParams
import core.model.Project
import core.util.extensionName
import core.util.runCatchingCancellable
import core.util.toList
import core.util.waitFileSelection
import csstype.ClassName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mui.icons.material.CloudUpload
import mui.material.AlertColor
import mui.material.Button
import mui.material.ButtonColor
import mui.material.ButtonVariant
import org.w3c.files.File
import react.ChildrenBuilder
import react.Props
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.span
import react.useState
import ui.common.DialogErrorState
import ui.common.ProgressProps
import ui.common.errorDialog
import ui.common.formatIcon
import ui.common.messageBar
import ui.common.optionRow
import ui.common.pageHeader
import ui.common.progress
import ui.common.scopedFC
import ui.common.sectionHeader
import ui.external.Cookies
import ui.external.react.FileDrop
import ui.strings.Strings
import ui.strings.string

private const val FEATURED_FORMAT_COUNT = 12

val Importer =
    scopedFC<ImporterProps> { props, scope ->
        var loadingProgress by useState(ProgressProps.Initial)
        var params by useState { loadImportParamsFromCookies() ?: ImportParams() }
        var snackbarError by useState(SnackbarErrorState())
        var dialogError by useState(DialogErrorState())
        var showAllFormats by useState(false)

        suspend fun checkFilesToImport(
            files: List<File>,
            multipleMode: Boolean,
        ) {
            val onError = { t: Throwable ->
                console.log(t)
                if (t is UnsupportedFileFormatError) {
                    val message =
                        when (t) {
                            is UnsupportedLegacyPpsfError -> string(Strings.UnsupportedLegacyPpsfError)
                            else -> t.message ?: t.toString()
                        }
                    snackbarError = SnackbarErrorState(true, message)
                } else {
                    dialogError =
                        DialogErrorState(
                            isShowing = true,
                            title = string(Strings.ImportErrorDialogTitle),
                            message = t.stackTraceToString(),
                        )
                }
            }

            val fileFormat =
                runCatchingCancellable { getFileFormat(files, props) }
                    .onFailure(onError)
                    .getOrElse { return }

            when {
                fileFormat == null -> {
                    snackbarError = SnackbarErrorState(true, string(Strings.UnsupportedFileTypeImportError))
                }
                !fileFormat.multipleFile && !multipleMode && files.count() > 1 -> {
                    snackbarError =
                        SnackbarErrorState(
                            true,
                            string(Strings.MultipleFileImportError, "format" to fileFormat.name),
                        )
                }
                else ->
                    import(
                        scope,
                        files,
                        fileFormat,
                        setProgress = { loadingProgress = it },
                        onError,
                        props,
                        params,
                    )
            }
        }

        fun closeMessageBar() {
            snackbarError = snackbarError.copy(isShowing = false)
        }

        fun closeErrorDialog() {
            dialogError = dialogError.copy(isShowing = false)
        }

        pageHeader(
            titleKey = Strings.ImportProjectCaption,
            subtitle = string(Strings.AppTagline),
        )

        div {
            onClick = {
                scope.launch {
                    val accept = props.formats.joinToString(",") { it.extension }
                    val files = waitFileSelection(accept = accept, multiple = true)
                    checkFilesToImport(files, params.multipleMode)
                }
            }
            buildFileDrop(scope) { checkFilesToImport(it, params.multipleMode) }
        }

        buildSupportedFormats(props.formats, showAllFormats) { showAllFormats = it }
        buildConfigurations(params) { params = it }

        messageBar(
            isShowing = snackbarError.isShowing,
            message = snackbarError.message,
            close = { closeMessageBar() },
            color = AlertColor.error,
        )

        errorDialog(
            state = dialogError,
            close = { closeErrorDialog() },
        )

        progress(loadingProgress)
    }

private fun ChildrenBuilder.buildFileDrop(
    scope: CoroutineScope,
    onFiles: suspend (List<File>) -> Unit,
) {
    FileDrop {
        onDrop = { files, _ ->
            scope.launch { onFiles(files.toList()) }
        }
        CloudUpload {
            className = ClassName("uf-dropzone-icon")
            fontSize = "large".asDynamic()
        }
        h2 {
            className = ClassName("uf-dropzone-title")
            +string(Strings.ImportFileDescription)
        }
        p {
            className = ClassName("uf-dropzone-subtitle")
            +string(Strings.ImportFileSubDescription)
        }
        Button {
            variant = ButtonVariant.contained
            color = ButtonColor.secondary
            +string(Strings.ChooseFilesButton)
        }
    }
}

private fun ChildrenBuilder.buildSupportedFormats(
    formats: List<Format>,
    showAll: Boolean,
    onToggleShowAll: (Boolean) -> Unit,
) {
    div {
        className = ClassName("uf-section")
        sectionHeader(
            title = string(Strings.SupportedFormatsLabel),
            count = formats.size.toString(),
        ) {
            Button {
                color = ButtonColor.inherit
                variant = ButtonVariant.text
                onClick = { onToggleShowAll(!showAll) }
                +string(
                    if (showAll) Strings.ShowFewerFormats else Strings.ShowAllFormats,
                    "count" to formats.size.toString(),
                )
            }
        }
        val visibleFormats = if (showAll) formats else formats.take(FEATURED_FORMAT_COUNT)
        div {
            className = ClassName("uf-format-chips")
            visibleFormats.forEach { format ->
                div {
                    className = ClassName("uf-format-chip")
                    title = format.description.orEmpty()
                    formatIcon(format)
                    span { +format.displayName }
                    span {
                        className = ClassName("uf-extension")
                        +".${format.extension.lowercase()}"
                    }
                }
            }
        }
    }
}

private fun ChildrenBuilder.buildConfigurations(
    params: ImportParams,
    onNewParams: (ImportParams) -> Unit,
) {
    div {
        className = ClassName("uf-section")
        sectionHeader(title = string(Strings.ImportOptionsLabel))
        optionRow(
            label = string(Strings.UseSimpleImport),
            checked = params.simpleImport,
            tooltip = string(Strings.UseSimpleImportDescription),
            onSwitched = { onNewParams(params.copy(simpleImport = it)) },
        )
        optionRow(
            label = string(Strings.UseMultipleMode),
            checked = params.multipleMode,
            tooltip = string(Strings.UseMultipleModeDescription),
            onSwitched = { onNewParams(params.copy(multipleMode = it)) },
        )
    }
}

private fun import(
    scope: CoroutineScope,
    files: List<File>,
    format: Format,
    setProgress: (ProgressProps) -> Unit,
    onError: (Throwable) -> Unit,
    props: ImporterProps,
    params: ImportParams,
) {
    scope.launch {
        runCatchingCancellable {
            delay(100)
            val parseFunction = format.parser
            val projects =
                if (params.multipleMode) {
                    val total = files.count()
                    console.log("Importing $total files...")
                    val projects =
                        files.mapIndexed { index, file ->
                            setProgress(ProgressProps(isShowing = true, total = total, current = index + 1))
                            val project = parseFunction(listOf(file), params).lyricsTypeAnalysed().requireValid()
                            console.log("Imported ${index + 1} of $total files")
                            project
                        }
                    console.log("A batch of $total projects are imported successfully.")
                    projects
                } else {
                    setProgress(ProgressProps(isShowing = true))
                    val project = parseFunction(files, params).lyricsTypeAnalysed().requireValid()
                    console.log("Project is imported successfully.")
                    console.log(project)
                    listOf(project)
                }
            saveImportParamsToCookies(params)
            props.onImported.invoke(projects)
        }.onFailure { t ->
            onError(t)
            setProgress(ProgressProps.Initial)
        }
    }
}

private suspend fun getFileFormat(
    files: List<File>,
    props: ImporterProps,
): Format? {
    val extensions = files.map { it.extensionName }.distinct()
    if (extensions.count() > 1) return null

    return props.formats.find { it.match(files) }
}

private fun loadImportParamsFromCookies() =
    Cookies
        .get(IMPORT_PARAMS_COOKIE_NAME)
        ?.takeIf { it.isNotBlank() }
        ?.let(ImportParamsJson::parse)

private fun saveImportParamsToCookies(params: ImportParams) =
    Cookies.set(IMPORT_PARAMS_COOKIE_NAME, ImportParamsJson.generate(params))

private const val IMPORT_PARAMS_COOKIE_NAME = "import_params"

external interface ImporterProps : Props {
    var formats: List<Format>
    var onImported: (List<Project>) -> Unit
}

data class SnackbarErrorState(
    val isShowing: Boolean = false,
    val message: String = "",
)
