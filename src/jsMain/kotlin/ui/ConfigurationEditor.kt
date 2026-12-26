package ui

import core.model.ChinesePinyinConversionState
import core.model.Configs
import core.model.ExportResult
import core.model.Feature
import core.model.FeatureConfig
import core.model.Format
import core.model.JapaneseLyricsConversionState
import core.model.JapaneseLyricsType
import core.model.LyricsMappingState
import core.model.LyricsReplacementState
import core.model.PhonemesConversionState
import core.model.PitchConversionState
import core.model.Project
import core.model.ProjectSplitState
import core.model.ProjectZoomState
import core.model.SlightRestsFillingState
import core.process.RESTS_FILLING_MAX_LENGTH_DENOMINATOR_DEFAULT
import core.process.applyConfigs
import core.process.buildFeatureConfigs
import core.process.deduplicateFileNames
import core.process.lyrics.LyricsMappingRequest
import core.process.lyrics.LyricsReplacementRequest
import core.process.phonemes.PhonemesMappingRequest
import core.process.projectZoomFactorOptions
import core.util.runCatchingCancellable
import csstype.ClassName
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mui.icons.material.ArrowForward
import mui.material.Button
import mui.material.ButtonColor
import mui.material.ButtonVariant
import mui.material.Typography
import mui.material.styles.TypographyVariant
import org.w3c.dom.get
import react.ChildrenBuilder
import react.Props
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import react.useMemo
import react.useState
import ui.common.DialogErrorState
import ui.common.DialogWarningState
import ui.common.ProgressProps
import ui.common.errorDialog
import ui.common.formatIcon
import ui.common.pageHeader
import ui.common.progress
import ui.common.scopedFC
import ui.common.warningDialog
import ui.configuration.ChinesePinyinConversionBlock
import ui.configuration.JapaneseLyricsConversionBlock
import ui.configuration.LyricsMappingBlock
import ui.configuration.LyricsReplacementBlock
import ui.configuration.PhonemesConversionBlock
import ui.configuration.PitchConversionBlock
import ui.configuration.ProjectSplitBlock
import ui.configuration.ProjectZoomBlock
import ui.configuration.SlightRestsFillingBlock
import ui.strings.Strings
import ui.strings.string

val ConfigurationEditor =
    scopedFC<ConfigurationEditorProps> { props, scope ->
        var progress by useState(ProgressProps.Initial)

        val currentConfigs =
            useMemo {
                val configs =
                    window.localStorage["currentConfigs"]?.let {
                        json.decodeFromString<Configs>(it)
                    }
                if (configs != null) console.log("Restored configs from localStorage", configs)
                configs
            }

        val (japaneseLyricsConversion, setJapaneseLyricsConversion) =
            useState {
                currentConfigs?.japaneseLyricsConversion?.let {
                    return@useState it
                }

                val japaneseLyricsAnalysedType =
                    props.projects
                        .map { it.japaneseLyricsType }
                        .distinct()
                        .singleOrNull() ?: JapaneseLyricsType.Unknown
                val doJapaneseLyricsConversion = japaneseLyricsAnalysedType != JapaneseLyricsType.Unknown
                val fromLyricsType: JapaneseLyricsType?
                val toLyricsType: JapaneseLyricsType?

                if (doJapaneseLyricsConversion) {
                    fromLyricsType = japaneseLyricsAnalysedType
                    toLyricsType = japaneseLyricsAnalysedType.findBestConversionTargetIn(props.outputFormat)
                } else {
                    fromLyricsType = null
                    toLyricsType = null
                }
                JapaneseLyricsConversionState(
                    doJapaneseLyricsConversion,
                    japaneseLyricsAnalysedType,
                    fromLyricsType,
                    toLyricsType,
                )
            }
        val (chinesePinyinConversion, setChinesePinyinConversion) =
            useState {
                currentConfigs?.chinesePinyinConversion?.let {
                    return@useState it
                }

                ChinesePinyinConversionState(
                    isOn = false,
                )
            }
        val (lyricsReplacement, setLyricsReplacement) =
            useState {
                currentConfigs?.lyricsReplacement?.let {
                    return@useState it
                }

                val preset = LyricsReplacementRequest.getPreset(props.projects.first().format, props.outputFormat)
                if (preset == null) {
                    LyricsReplacementState(false, LyricsReplacementRequest())
                } else {
                    LyricsReplacementState(true, preset)
                }
            }
        val (lyricsMapping, setLyricsMapping) =
            useState {
                currentConfigs?.lyricsMapping?.let {
                    return@useState it
                }

                LyricsMappingState(
                    isOn = false,
                    presetName = null,
                    request = LyricsMappingRequest(),
                )
            }
        val (slightRestsFilling, setSlightRestsFilling) =
            useState {
                currentConfigs?.slightRestsFilling?.let {
                    return@useState it
                }

                SlightRestsFillingState(
                    true,
                    RESTS_FILLING_MAX_LENGTH_DENOMINATOR_DEFAULT,
                )
            }
        val (pitchConversion, setPitchConversion) =
            useState {
                val isOn = currentConfigs?.pitchConversion?.isOn

                val hasPitchData = props.projects.any { Feature.ConvertPitch.isAvailable(it) }
                val isPitchConversionAvailable =
                    hasPitchData &&
                        props.outputFormat.availableFeaturesForGeneration.contains(Feature.ConvertPitch)
                PitchConversionState(
                    isAvailable = isPitchConversionAvailable,
                    isOn = isOn ?: isPitchConversionAvailable,
                )
            }
        val (projectZoom, setProjectZoom) =
            useState {
                currentConfigs?.projectZoom?.let {
                    return@useState it
                }

                ProjectZoomState(
                    isOn = false,
                    factor = projectZoomFactorOptions.first(),
                    hasWarning = false,
                )
            }
        val (projectSplit, setProjectSplit) =
            useState {
                val projectSplit = currentConfigs?.projectSplit

                ProjectSplitState(
                    isAvailable = props.outputFormat.availableFeaturesForGeneration.contains(Feature.SplitProject),
                    isOn = projectSplit?.isOn ?: false,
                    maxTrackCountInput =
                        projectSplit?.maxTrackCountInput
                            ?: FeatureConfig.SplitProject
                                .getDefault(props.outputFormat)
                                .maxTrackCount
                                .toString(),
                )
            }
        val (phonemesConversion, setPhonemesConversion) =
            useState {
                currentConfigs?.phonemesConversion?.let {
                    return@useState it
                }

                val hasPhonemes = props.projects.any { Feature.ConvertPhonemes.isAvailable(it) }
                val isAvailable =
                    hasPhonemes &&
                        props.outputFormat.availableFeaturesForGeneration.contains(Feature.ConvertPhonemes)
                // Enable for VOCALOID -> VOCALOID or UfData by default
                val enabledFormats = Format.vocaloidFormats.plus(Format.UfData)
                val isOn =
                    isAvailable &&
                        (
                            (
                                props.projects.all { it.format in enabledFormats } &&
                                    props.outputFormat in enabledFormats
                            ) ||
                                props.projects.all { it.format == props.outputFormat }
                        )
                PhonemesConversionState(
                    isAvailable = isAvailable,
                    isOn = isOn,
                    useMapping = false,
                    mappingPresetName = null,
                    mappingRequest = PhonemesMappingRequest(),
                )
            }
        var dialogError by useState(DialogErrorState())

        fun isReady() =
            listOf(
                japaneseLyricsConversion,
                chinesePinyinConversion,
                lyricsReplacement,
                lyricsMapping,
                slightRestsFilling,
                pitchConversion,
                projectZoom,
                projectSplit,
            ).all { it.isReady }

        fun closeErrorDialog() {
            dialogError = dialogError.copy(isShowing = false)
        }

        pageHeader(
            titleKey = Strings.ConfigurationEditorCaption,
            subtitle = string(Strings.ConversionRouteLabel),
        )
        buildPipeline(props)
        var sectionNumber = 0

        fun ChildrenBuilder.configCard(block: ChildrenBuilder.() -> Unit) {
            sectionNumber++
            div {
                className = ClassName("uf-config-section")
                span {
                    className = ClassName("uf-config-number")
                    +if (sectionNumber < 10) "0$sectionNumber" else sectionNumber.toString()
                }
                div {
                    className = ClassName("uf-config-content")
                    block()
                }
            }
        }
        configCard {
            JapaneseLyricsConversionBlock {
                this.projects = props.projects
                this.outputFormat = props.outputFormat
                initialState = japaneseLyricsConversion
                submitState = setJapaneseLyricsConversion
            }
        }
        configCard {
            ChinesePinyinConversionBlock {
                initialState = chinesePinyinConversion
                submitState = setChinesePinyinConversion
            }
        }
        configCard {
            LyricsReplacementBlock {
                initialState = lyricsReplacement
                submitState = setLyricsReplacement
            }
        }
        configCard {
            LyricsMappingBlock {
                initialState = lyricsMapping
                submitState = setLyricsMapping
            }
        }
        if (phonemesConversion.isAvailable) {
            configCard {
                PhonemesConversionBlock {
                    this.sourceFormat = props.projects.first().format
                    this.targetFormat = props.outputFormat
                    initialState = phonemesConversion
                    submitState = setPhonemesConversion
                }
            }
        }
        configCard {
            SlightRestsFillingBlock {
                initialState = slightRestsFilling
                submitState = setSlightRestsFilling
            }
        }
        if (pitchConversion.isAvailable) {
            configCard {
                PitchConversionBlock {
                    initialState = pitchConversion
                    submitState = setPitchConversion
                }
            }
        }
        configCard {
            ProjectZoomBlock {
                this.projects = props.projects
                initialState = projectZoom
                submitState = setProjectZoom
            }
        }
        if (projectSplit.isAvailable) {
            configCard {
                ProjectSplitBlock {
                    initialState = projectSplit
                    submitState = setProjectSplit
                }
            }
        }
        val enabledCount =
            listOf(
                japaneseLyricsConversion.isOn,
                chinesePinyinConversion.isOn,
                lyricsReplacement.isOn,
                lyricsMapping.isOn,
                phonemesConversion.isOn,
                slightRestsFilling.isOn,
                pitchConversion.isOn,
                projectZoom.isOn,
                projectSplit.isOn,
            ).count { it }
        buildNextButton(
            scope,
            props,
            isEnabled = isReady(),
            activeOptionsLabel = string(Strings.ActiveOptionsLabel, "count" to enabledCount.toString()),
            japaneseLyricsConversion,
            chinesePinyinConversion,
            lyricsReplacement,
            lyricsMapping,
            slightRestsFilling,
            pitchConversion,
            projectZoom,
            projectSplit,
            phonemesConversion,
            setProgress = { progress = it },
            onDialogError = { dialogError = it },
        )

        errorDialog(
            state = dialogError,
            close = { closeErrorDialog() },
        )

        progress(progress)

        multipleModeWarning(props.projects, props.outputFormat)
    }

private fun ChildrenBuilder.buildPipeline(props: ConfigurationEditorProps) {
    val sourceFormat = props.projects.first().format
    div {
        className = ClassName("uf-route")
        formatIcon(sourceFormat)
        +sourceFormat.displayName
        ArrowForward { className = ClassName("uf-route-arrow") }
        formatIcon(props.outputFormat)
        +props.outputFormat.displayName
    }
}

private fun ChildrenBuilder.buildNextButton(
    scope: CoroutineScope,
    props: ConfigurationEditorProps,
    isEnabled: Boolean,
    activeOptionsLabel: String,
    japaneseLyricsConversion: JapaneseLyricsConversionState,
    chinesePinyinConversion: ChinesePinyinConversionState,
    lyricsReplacement: LyricsReplacementState,
    lyricsMapping: LyricsMappingState,
    slightRestsFilling: SlightRestsFillingState,
    pitchConversion: PitchConversionState,
    projectZoom: ProjectZoomState,
    projectSplit: ProjectSplitState,
    phonemesConversion: PhonemesConversionState,
    setProgress: (ProgressProps) -> Unit,
    onDialogError: (DialogErrorState) -> Unit,
) {
    div {
        className = ClassName("uf-bottom-actions")
        Typography {
            variant = TypographyVariant.body2
            +activeOptionsLabel
        }
        Button {
            color = ButtonColor.secondary
            variant = ButtonVariant.contained
            disabled = !isEnabled
            onClick = {
                process(
                    scope,
                    props,
                    japaneseLyricsConversion,
                    chinesePinyinConversion,
                    lyricsReplacement,
                    lyricsMapping,
                    slightRestsFilling,
                    pitchConversion,
                    projectZoom,
                    projectSplit,
                    phonemesConversion,
                    setProgress,
                    onDialogError,
                )
            }
            +string(Strings.NextButton)
        }
    }
}

private fun process(
    scope: CoroutineScope,
    props: ConfigurationEditorProps,
    japaneseLyricsConversion: JapaneseLyricsConversionState,
    chinesePinyinConversion: ChinesePinyinConversionState,
    lyricsReplacement: LyricsReplacementState,
    lyricsMapping: LyricsMappingState,
    slightRestsFilling: SlightRestsFillingState,
    pitchConversion: PitchConversionState,
    projectZoom: ProjectZoomState,
    projectSplit: ProjectSplitState,
    phonemesConversion: PhonemesConversionState,
    setProgress: (ProgressProps) -> Unit,
    onDialogError: (DialogErrorState) -> Unit,
) {
    scope.launch {
        runCatchingCancellable {
            val format = props.outputFormat
            val currentConfigs =
                Configs(
                    japaneseLyricsConversion,
                    chinesePinyinConversion,
                    lyricsReplacement,
                    lyricsMapping,
                    slightRestsFilling,
                    pitchConversion,
                    projectZoom,
                    projectSplit,
                    phonemesConversion,
                )
            val results =
                props.projects.mapIndexed { index, inputProject ->
                    setProgress(ProgressProps(isShowing = true, total = props.projects.size, current = index + 1))
                    val project = applyConfigs(inputProject, format, currentConfigs)
                    val featureConfigs = buildFeatureConfigs(project, format, currentConfigs)
                    delay(100)
                    val result = format.generator.invoke(project, featureConfigs)
                    console.log("Finished processing project ${project.name}. ${index + 1}/${props.projects.size}")
                    result
                }
            window.localStorage.setItem("currentConfigs", json.encodeToString(currentConfigs))

            val adjustedResults = deduplicateFileNames(results)
            props.onFinished.invoke(adjustedResults, format)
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

private fun ChildrenBuilder.multipleModeWarning(
    projects: List<Project>,
    outputFormat: Format,
) {
    val shouldWarn =
        useMemo(projects, outputFormat) {
            projects.size > 1 && projects.first().format.multipleFile && outputFormat.multipleFile.not()
        }
    val (closed, setClosed) = useState(false)
    warningDialog(
        id = "isMultipleModeForSingleFileFormat",
        state =
            DialogWarningState(
                isShowing = shouldWarn && !closed,
                title = string(Strings.MultipleModeForMultipleFileFormatWarningTitle),
                message = string(Strings.MultipleModeForMultipleFileFormatWarningDescription),
            ),
        close = { setClosed(true) },
    )
}

private val json =
    Json {
        ignoreUnknownKeys = true
    }

external interface ConfigurationEditorProps : Props {
    var projects: List<Project>
    var outputFormat: Format
    var onFinished: (List<ExportResult>, Format) -> Unit
}
