package core.process

import core.model.ChinesePinyinConversionState
import core.model.Configs
import core.model.ExportResult
import core.model.Feature
import core.model.FeatureConfig
import core.model.Format
import core.model.JapaneseLyricsConversionState
import core.model.LyricsMappingState
import core.model.LyricsReplacementState
import core.model.PhonemesConversionState
import core.model.PitchConversionState
import core.model.Project
import core.model.ProjectSplitState
import core.model.ProjectZoomState
import core.model.SlightRestsFillingState
import core.model.contains
import core.process.lyrics.chinese.convertChineseLyricsToPinyin
import core.process.lyrics.japanese.convertJapaneseLyrics
import core.process.lyrics.mapLyrics
import core.process.lyrics.replaceLyrics
import core.process.phonemes.mapPhonemes
import core.util.runIf
import core.util.runIfAllNotNull
import kotlinx.coroutines.delay

suspend fun processProject(
    inputProject: Project,
    outputFormat: Format,
    configs: Configs,
): ExportResult {
    val project = applyConfigs(inputProject, outputFormat, configs)
    val featureConfigs = buildFeatureConfigs(project, outputFormat, configs)
    delay(1)
    return outputFormat.generator.invoke(project, featureConfigs)
}

suspend fun processProjects(
    projects: List<Project>,
    outputFormat: Format,
    configs: Configs,
    onProgress: ((current: Int, total: Int) -> Unit)? = null,
): List<ExportResult> {
    val results =
        projects.mapIndexed { index, inputProject ->
            onProgress?.invoke(index + 1, projects.size)
            val result = processProject(inputProject, outputFormat, configs)
            result
        }
    return deduplicateFileNames(results)
}

fun applyConfigs(
    inputProject: Project,
    outputFormat: Format,
    configs: Configs,
): Project {
    val japaneseLyricsConversion = configs.japaneseLyricsConversion
    val chinesePinyinConversion = configs.chinesePinyinConversion
    val lyricsReplacement = configs.lyricsReplacement
    val lyricsMapping = configs.lyricsMapping
    val slightRestsFilling = configs.slightRestsFilling
    val projectZoom = configs.projectZoom
    val phonemesConversion = configs.phonemesConversion

    return inputProject
        .runIf(japaneseLyricsConversion.isOn) {
            val fromType = japaneseLyricsConversion.fromType
            val toType = japaneseLyricsConversion.toType
            runIfAllNotNull(fromType, toType) { nonNullFromType, nonNullToType ->
                convertJapaneseLyrics(
                    copy(japaneseLyricsType = nonNullFromType),
                    nonNullToType,
                    outputFormat,
                )
            }
        }.runIf(chinesePinyinConversion.isOn) {
            convertChineseLyricsToPinyin(this)
        }.runIf(lyricsReplacement.isOn) {
            replaceLyrics(lyricsReplacement.request)
        }.runIf(lyricsMapping.isOn) {
            mapLyrics(lyricsMapping.request)
        }.runIf(slightRestsFilling.isOn) {
            fillRests(slightRestsFilling.excludedMaxLength)
        }.runIf(projectZoom.isOn) {
            zoom(projectZoom.factorValue)
        }.mapPhonemes(phonemesConversion.resolvedMappingRequest)
}

fun buildFeatureConfigs(
    project: Project,
    outputFormat: Format,
    configs: Configs,
): List<FeatureConfig> {
    val pitchConversion = configs.pitchConversion
    val projectSplit = configs.projectSplit
    return buildList {
        if (pitchConversion.isOn) add(FeatureConfig.ConvertPitch)
        if (projectSplit.isOn) {
            add(FeatureConfig.SplitProject(projectSplit.maxTrackCountInput.toInt()))
        }
    }.filter {
        it.type.isAvailable.invoke(project) &&
            outputFormat.availableFeaturesForGeneration.contains(it.type)
    }
}

fun deduplicateFileNames(results: List<ExportResult>): List<ExportResult> =
    results.mapIndexed { index, result ->
        val fileName = result.fileName
        val adjustedFileName =
            if (results.any { it != result && it.fileName == fileName }) {
                val extension = fileName.substringAfterLast(".")
                val name = fileName.substringBeforeLast(".")
                "$name-$index.$extension"
            } else {
                fileName
            }
        ExportResult(blob = result.blob, fileName = adjustedFileName, notifications = result.notifications)
    }

fun defaultConfigs(
    projects: List<Project>,
    outputFormat: Format,
): Configs {
    val detectedType = projects.firstOrNull()?.japaneseLyricsType ?: core.model.JapaneseLyricsType.Unknown
    val isProjectSplitAvailable = projects.size <= 1
    val hasPitchData = projects.any { Feature.ConvertPitch.isAvailable(it) }
    val isPitchConversionAvailable =
        hasPitchData && outputFormat.availableFeaturesForGeneration.contains(Feature.ConvertPitch)

    val hasPhonemes = projects.any { Feature.ConvertPhonemes.isAvailable(it) }
    val isPhonemesConversionAvailable =
        hasPhonemes && outputFormat.availableFeaturesForGeneration.contains(Feature.ConvertPhonemes)
    val enabledFormats = Format.vocaloidFormats + Format.UfData
    val phonemesOnByDefault =
        isPhonemesConversionAvailable &&
            (
                (projects.all { it.format in enabledFormats } && outputFormat in enabledFormats) ||
                    projects.all { it.format == outputFormat }
            )

    return Configs(
        japaneseLyricsConversion =
            JapaneseLyricsConversionState(
                isOn = false,
                detectedType = detectedType,
                fromType = detectedType,
                toType = null,
            ),
        chinesePinyinConversion = ChinesePinyinConversionState(isOn = false),
        lyricsReplacement =
            LyricsReplacementState(
                isOn = false,
                request = core.process.lyrics.LyricsReplacementRequest(),
            ),
        lyricsMapping =
            LyricsMappingState(
                isOn = false,
                presetName = null,
                request = core.process.lyrics.LyricsMappingRequest(),
            ),
        slightRestsFilling = SlightRestsFillingState(isOn = false, excludedMaxLengthDenominator = 16),
        pitchConversion = PitchConversionState(isAvailable = isPitchConversionAvailable, isOn = false),
        projectZoom = ProjectZoomState(isOn = false, factor = "1", hasWarning = false),
        projectSplit = ProjectSplitState(isAvailable = isProjectSplitAvailable, isOn = false, maxTrackCountInput = "1"),
        phonemesConversion =
            PhonemesConversionState(
                isAvailable = isPhonemesConversionAvailable,
                isOn = phonemesOnByDefault,
                useMapping = false,
                mappingPresetName = null,
                mappingRequest = core.process.phonemes.PhonemesMappingRequest(),
            ),
    )
}
