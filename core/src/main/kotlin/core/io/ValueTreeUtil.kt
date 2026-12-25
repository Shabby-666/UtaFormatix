package core.io

import core.external.ValueTree
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.createValueTree
import core.model.toVariantType
import kotlin.math.floor

/**
 * Shared helpers for the VoiSona formats (TSSLN / TSSPRJ / TSMSLN), whose files are
 * JUCE ValueTree binaries.
 */
internal fun childrenOf(
    tree: ValueTree,
    type: String,
): List<ValueTree> = tree.children.filter { it.type == type }

internal fun valueTreeNode(
    type: String,
    attributes: dynamic = attributesOf(),
    children: List<ValueTree> = listOf(),
): ValueTree =
    createValueTree().also {
        it.type = type
        it.attributes = attributes
        it.children = children.toTypedArray()
    }

internal fun attributesOf(vararg pairs: Pair<String, dynamic>): dynamic {
    val attributes: dynamic = js("({})")
    pairs.forEach { (key, value) -> attributes[key] = value }
    return attributes
}

/**
 * Converts the beat ("Time") nodes of the given VoiSona "Song" trees to time signatures.
 * A clock unit is [TICK_RATE] ticks.
 */
internal fun parseVoiSonaTimeSignatures(songTrees: List<ValueTree>): List<TimeSignature> {
    val timeSignatureTrees =
        songTrees
            .flatMap { song -> childrenOf(song, "Beat") }
            .flatMap { beat -> childrenOf(beat, "Time") }
            .sortedBy { it.attributes.Clock.value as? Int ?: 0 }
    val timeSignatures = mutableListOf<TimeSignature>()
    var currentBeatIndex = 0
    var currentMeasureIndex = 0
    var beatLength = 4.0
    for (timeSignatureTree in timeSignatureTrees) {
        val numerator = timeSignatureTree.attributes.Beats.value as? Int ?: return timeSignatures
        val denominator = timeSignatureTree.attributes.BeatType.value as? Int ?: return timeSignatures
        val clock = timeSignatureTree.attributes.Clock.value as? Int ?: 0
        val beatIndex = floor(clock / TICK_RATE / TICKS_IN_BEAT).toInt()
        val beatNum = beatIndex - currentBeatIndex
        if (beatNum < 0) return timeSignatures
        val measureIndex = (currentMeasureIndex + beatNum / beatLength).toInt()
        beatLength = numerator.toDouble() / denominator * 4
        currentBeatIndex = beatIndex
        currentMeasureIndex = measureIndex
        timeSignatures.add(TimeSignature(measureIndex, numerator, denominator))
    }
    return timeSignatures
}

/**
 * Converts time signatures to VoiSona "Time" nodes.
 */
internal fun generateVoiSonaTimeSignatures(timeSignatures: List<TimeSignature>): List<ValueTree> {
    val result = mutableListOf<ValueTree>()
    var currentBeat = 0
    var currentMeasure = 0
    var beatLength = 4.0
    for (timeSignature in timeSignatures) {
        val numMeasure = timeSignature.measurePosition - currentMeasure
        currentBeat += (numMeasure * beatLength).toInt()
        beatLength = timeSignature.numerator.toDouble() / timeSignature.denominator * 4
        currentMeasure = timeSignature.measurePosition
        result.add(
            valueTreeNode(
                "Time",
                attributesOf(
                    "Clock" to (currentBeat * TICKS_IN_BEAT * TICK_RATE).toInt().toVariantType(),
                    "Beats" to timeSignature.numerator.toVariantType(),
                    "BeatType" to timeSignature.denominator.toVariantType(),
                ),
            ),
        )
    }
    return result
}

/**
 * Converts tempos to VoiSona "Sound" nodes.
 */
internal fun generateVoiSonaTempos(tempos: List<Tempo>): List<ValueTree> =
    tempos.map {
        valueTreeNode(
            "Sound",
            attributesOf(
                "Clock" to (it.tickPosition * TICK_RATE).toInt().toVariantType(),
                "Tempo" to it.bpm.toVariantType(),
            ),
        )
    }

/**
 * Converts the notes of a track to VoiSona "Note" nodes.
 */
internal fun generateVoiSonaNotes(track: Track?): List<ValueTree> =
    track?.notes.orEmpty().map {
        valueTreeNode(
            "Note",
            attributesOf(
                "Clock" to (it.tickOn * TICK_RATE).toInt().toVariantType(),
                "Duration" to ((it.tickOff - it.tickOn) * TICK_RATE).toInt().toVariantType(),
                "PitchStep" to (it.key % 12).toVariantType(),
                "PitchOctave" to (it.key / 12 + OCTAVE_OFFSET).toVariantType(),
                "Lyric" to it.lyric.toVariantType(),
                "Syllabic" to 3.toVariantType(),
                "Phoneme" to (it.phoneme ?: "").replace(" ", ",").toVariantType(),
                "DoReMi" to true.toVariantType(),
                "NoteLanguage" to 1.toVariantType(),
                "AnalyzedNoteLanguage" to 1.toVariantType(),
            ),
        )
    }

/**
 * The note key is stored as an octave and a step, with the octave counted from -1.
 */
internal const val OCTAVE_OFFSET = -1

/**
 * A clock unit is [TICK_RATE] ticks in the VoiSona formats.
 */
internal const val TICK_RATE = 2.0
