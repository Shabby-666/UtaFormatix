@file:OptIn(ExperimentalJsExport::class)

package core.model

import core.process.evalFractionOrNull
import core.process.lyrics.LyricsMappingRequest
import core.process.lyrics.LyricsReplacementRequest
import core.process.phonemes.PhonemesMappingRequest
import kotlinx.serialization.Serializable

@JsExport
@Serializable
abstract class SubState {
    open val isReady: Boolean = true
}

@JsExport
@Serializable
data class JapaneseLyricsConversionState(
    val isOn: Boolean = false,
    val detectedType: JapaneseLyricsType = JapaneseLyricsType.Unknown,
    val fromType: JapaneseLyricsType? = JapaneseLyricsType.Unknown,
    val toType: JapaneseLyricsType? = null,
) : SubState() {
    override val isReady: Boolean get() = if (isOn) fromType != null && toType != null else true
}

@JsExport
@Serializable
data class ChinesePinyinConversionState(
    val isOn: Boolean = false,
) : SubState()

@JsExport
@Serializable
data class LyricsReplacementState(
    val isOn: Boolean = false,
    val request: LyricsReplacementRequest = LyricsReplacementRequest(),
) : SubState() {
    override val isReady: Boolean get() = if (isOn) request.isValid else true
}

@JsExport
@Serializable
data class LyricsMappingState(
    val isOn: Boolean = false,
    val presetName: String? = null,
    val request: LyricsMappingRequest = LyricsMappingRequest(),
) : SubState() {
    override val isReady: Boolean get() = if (isOn) request.isValid else true

    fun updatePresetName() =
        when {
            presetName == null -> this
            LyricsMappingRequest.findPreset(presetName) == request -> this
            else -> copy(presetName = null)
        }
}

@JsExport
@Serializable
data class PhonemesConversionState(
    val isAvailable: Boolean = false,
    val isOn: Boolean = false,
    val useMapping: Boolean = false,
    val mappingPresetName: String? = null,
    val mappingRequest: PhonemesMappingRequest = PhonemesMappingRequest(),
) : SubState() {
    override val isReady: Boolean get() = if (isAvailable && isOn && useMapping) mappingRequest.isValid else true

    val resolvedMappingRequest: PhonemesMappingRequest?
        get() =
            if (isOn) {
                if (useMapping) {
                    mappingRequest
                } else {
                    PhonemesMappingRequest("")
                }
            } else {
                null
            }

    fun updatePresetName() =
        when {
            mappingPresetName == null -> this
            PhonemesMappingRequest.findPreset(mappingPresetName) == mappingRequest -> this
            else -> copy(mappingPresetName = null)
        }
}

@JsExport
@Serializable
data class SlightRestsFillingState(
    val isOn: Boolean = false,
    val excludedMaxLengthDenominator: Int = 16,
) : SubState() {
    val excludedMaxLength: Long
        get() = (core.model.TICKS_IN_FULL_NOTE / excludedMaxLengthDenominator).toLong()
}

@JsExport
@Serializable
data class PitchConversionState(
    val isAvailable: Boolean = false,
    val isOn: Boolean = false,
) : SubState()

@JsExport
@Serializable
data class ProjectZoomState(
    val isOn: Boolean = false,
    val factor: String = "1",
    val hasWarning: Boolean = false,
) : SubState() {
    val factorValue: Double
        get() = factor.evalFractionOrNull()!!
}

@JsExport
@Serializable
data class ProjectSplitState(
    val isAvailable: Boolean = true,
    val isOn: Boolean = false,
    val maxTrackCountInput: String = "1",
) : SubState() {
    override val isReady: Boolean
        get() =
            if (isOn) {
                val maxTrackCount = maxTrackCountInput.toIntOrNull()
                maxTrackCount != null && maxTrackCount > 0
            } else {
                true
            }
}

@JsExport
@Serializable
data class Configs(
    val japaneseLyricsConversion: JapaneseLyricsConversionState = JapaneseLyricsConversionState(),
    val chinesePinyinConversion: ChinesePinyinConversionState = ChinesePinyinConversionState(),
    val lyricsReplacement: LyricsReplacementState = LyricsReplacementState(),
    val lyricsMapping: LyricsMappingState = LyricsMappingState(),
    val slightRestsFilling: SlightRestsFillingState = SlightRestsFillingState(),
    val pitchConversion: PitchConversionState = PitchConversionState(),
    val projectZoom: ProjectZoomState = ProjectZoomState(),
    val projectSplit: ProjectSplitState = ProjectSplitState(),
    val phonemesConversion: PhonemesConversionState = PhonemesConversionState(),
)
