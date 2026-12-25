package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.DEFAULT_LYRIC
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.process.pitch.TickTimeTransformer
import core.process.pitch.toTickTimeTransformer
import core.util.nameWithoutExtension
import core.util.readText
import org.w3c.dom.Element
import org.w3c.dom.XMLDocument
import org.w3c.dom.parsing.DOMParser
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * VocalSharp project file (.vspx), ported from LibreSVIP's `vspx` plugin.
 */
object Vspx {
    private const val DEFAULT_POR = 0.07
    private const val VSPX_BASE_DURATION = 122880L
    private const val VSPX_DURATION_STEP = 30720L
    private const val KEY_IN_OCTAVE = 12

    private val noteNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private data class Trill(
        val pos: Double = 0.25,
        val amplitude: Double = 0.0,
        val frequency: Double = 5.5,
        val phase: Double = 0.0,
    )

    private data class LocalNote(
        val tickOn: Long,
        val tickOff: Long,
        val key: Int,
        val trill: Trill? = null,
    ) {
        val length get() = tickOff - tickOn
    }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val document =
            runCatching { DOMParser().parseFromString(file.readText(), "text/xml") as XMLDocument }
                .getOrElse { throw IllegalFileException.IllegalVspxFile() }
        val root = document.documentElement ?: throw IllegalFileException.IllegalVspxFile()
        val rootName = root.tagName
        val projectNode =
            when {
                rootName.equals("VSPX", ignoreCase = true) ->
                    root.child("Project") ?: throw IllegalFileException.IllegalVspxFile()
                rootName.equals("Project", ignoreCase = true) -> root
                else -> throw IllegalFileException.IllegalVspxFile()
            }
        try {
            val defaultTrill =
                projectNode.child("DefaultTrill")?.let { parseTrill(it) } ?: Trill()
            val beats =
                projectNode.children("Beat").mapNotNull { beat ->
                    val barIndex = beat.childText("barIndex")?.toIntOrNull() ?: 0
                    val numerator = beat.childText("beatPerBar")?.toIntOrNull() ?: 4
                    val denominator = beat.childText("barDivide")?.toIntOrNull() ?: 4
                    TimeSignature(barIndex, numerator, denominator)
                }
            val timeSignatures =
                beats
                    .distinctBy { it.measurePosition }
                    .ifEmpty { listOf(TimeSignature.default) }
                    .sortedBy { it.measurePosition }
            val firstBarLength = barLength(timeSignatures.first())
            val rawTempos =
                projectNode.children("Tempo").mapNotNull { tempo ->
                    val pos = tempo.childText("pos")?.toIntOrNull() ?: 0
                    val bpm = tempo.childText("bpm")?.toDoubleOrNull() ?: return@mapNotNull null
                    Tempo(pos.toLong(), bpm)
                }
            val tempos =
                if (rawTempos.isEmpty()) {
                    listOf(Tempo(0, DEFAULT_BPM))
                } else {
                    listOf(rawTempos.first()) +
                        rawTempos.drop(1).map { it.copy(tickPosition = it.tickPosition + firstBarLength) }
                }
            val transformer = tempos.toTickTimeTransformer()
            val noteTracks = projectNode.children("NoteTrack")
            val tracks =
                noteTracks.mapIndexed { index, trackNode ->
                    parseTrack(index, trackNode, defaultTrill, transformer, params)
                }
            return Project(
                format = Format.Vspx,
                inputFiles = listOf(file),
                name = file.nameWithoutExtension,
                tracks = tracks,
                timeSignatures = timeSignatures,
                tempos = tempos.sortedBy { it.tickPosition },
                measurePrefix = 0,
                importWarnings = listOf(),
            )
        } catch (e: IllegalFileException) {
            throw e
        } catch (e: Throwable) {
            throw IllegalFileException.IllegalVspxFile()
        }
    }

    private fun parseTrack(
        index: Int,
        trackNode: Element,
        defaultTrill: Trill,
        transformer: TickTimeTransformer,
        params: ImportParams,
    ): Track {
        val localNotes =
            trackNode.children("Note").mapNotNull { noteNode ->
                val pitch = noteNode.childText("pitch") ?: return@mapNotNull null
                val pos = noteNode.childText("pos")?.toLongOrNull() ?: return@mapNotNull null
                val duration = noteNode.childText("duration")?.toLongOrNull() ?: return@mapNotNull null
                val key = noteToMidi(pitch) ?: return@mapNotNull null
                val trill = noteNode.child("trill")?.let { parseTrill(it) }
                LocalNote(pos, pos + duration, key, trill)
            }
        val notes =
            localNotes.mapIndexed { noteIndex, note ->
                Note(
                    id = noteIndex,
                    key = note.key,
                    lyric =
                        trackNode
                            .children("Note")
                            .getOrNull(noteIndex)
                            ?.childText("lyric")
                            ?.ifEmpty { null } ?: DEFAULT_LYRIC,
                    tickOn = note.tickOn,
                    tickOff = note.tickOff,
                )
            }
        val pitch =
            if (params.simpleImport) {
                null
            } else {
                parsePitch(trackNode, localNotes, defaultTrill, transformer)
            }
        val name = trackNode.childText("Name").orEmpty()
        return Track(
            id = index,
            name = name.ifEmpty { "Track ${index + 1}" },
            notes = notes,
            pitch = pitch,
        )
    }

    private fun parsePitch(
        trackNode: Element,
        notes: List<LocalNote>,
        defaultTrill: Trill,
        transformer: TickTimeTransformer,
    ): Pitch? {
        val por = trackNode.childText("por")?.toDoubleOrNull() ?: DEFAULT_POR
        val parameterNode = trackNode.child("Parameter") ?: return null
        val baseCurve = BasePitchCurve(notes, defaultTrill, por, transformer)
        val points = mutableListOf<Pair<Long, Double?>>()
        var prevTick: Long? = null
        for (pNode in parameterNode.children("P")) {
            val time =
                (pNode.childText("t") ?: pNode.getAttribute("t")?.takeIf { it.isNotEmpty() })?.toLongOrNull()
                    ?: continue
            val value =
                (pNode.childText("v") ?: pNode.getAttribute("v")?.takeIf { it.isNotEmpty() })?.toDoubleOrNull()
                    ?: continue
            val curTick = time
            if (prevTick == null) {
                points.add(curTick to null)
            } else if (curTick - prevTick > 1) {
                points.add(prevTick to null)
                points.add(curTick to null)
            }
            val secs = transformer.tickToSec(time)
            val baseKey = baseCurve.semitoneValueAt(secs)
            if (baseKey != null) {
                points.add(curTick to ((baseKey * 100 + value).roundToInt() / 100.0))
            }
            prevTick = curTick
        }
        if (points.size > 1) {
            val lastTick = points.last().first
            points.add(lastTick to null)
        }
        return points.takeIf { it.size > 2 }?.let { Pitch(it, isAbsolute = true) }
    }

    private fun parseTrill(node: Element): Trill =
        Trill(
            pos = node.childText("pos")?.toDoubleOrNull() ?: 0.25,
            amplitude = node.childText("amplitude")?.toDoubleOrNull() ?: 0.0,
            frequency = node.childText("frequency")?.toDoubleOrNull() ?: 5.5,
            phase = node.childText("phase")?.toDoubleOrNull() ?: 0.0,
        )

    private class BasePitchCurve(
        private val notes: List<LocalNote>,
        private val defaultTrill: Trill?,
        private val por: Double,
        private val transformer: TickTimeTransformer,
    ) {
        private data class KeySegment(
            val start: Double,
            val end: Double,
            val key: Double,
            val targetKey: Double = key,
            val interpolate: Boolean = false,
            val startSecs: Double = start,
            val endSecs: Double = end,
        )

        private data class VibratoSegment(
            val start: Double,
            val end: Double,
            val trill: Trill,
        )

        private val keySegments = mutableListOf<KeySegment>()
        private val vibratoSegments = mutableListOf<VibratoSegment>()

        init {
            if (notes.isEmpty()) {
                // no key segments
            } else if (notes.size == 1) {
                val note = notes[0]
                keySegments.add(KeySegment(0.0, Double.POSITIVE_INFINITY, note.key.toDouble()))
                (note.trill ?: defaultTrill)?.let { trill ->
                    val start = tickToSec(note.tickOn) + trill.pos
                    val end = tickToSec(note.tickOff)
                    if (end > start) {
                        vibratoSegments.add(VibratoSegment(start, end, trill))
                    }
                }
            } else {
                for (index in 0 until notes.size - 1) {
                    val prev = notes[index]
                    val next = notes[index + 1]
                    val isFirst = index == 0
                    val isLast = index == notes.size - 2
                    val prevStart = tickToSec(prev.tickOn)
                    val prevEnd = tickToSec(prev.tickOff)
                    val nextStart = tickToSec(next.tickOn)
                    val nextEnd = tickToSec(next.tickOff)
                    if (isFirst) {
                        keySegments.add(KeySegment(0.0, prevStart, prev.key.toDouble()))
                    }
                    val middle = (prevEnd + nextStart) / 2
                    keySegments.add(KeySegment(prevStart, middle, prev.key.toDouble()))
                    keySegments.add(KeySegment(middle, nextEnd, next.key.toDouble()))
                    if (isLast) {
                        keySegments.add(KeySegment(nextStart, Double.POSITIVE_INFINITY, next.key.toDouble()))
                        (next.trill ?: defaultTrill)?.let { trill ->
                            val start = nextStart + trill.pos
                            val end = nextEnd
                            if (end > start) vibratoSegments.add(VibratoSegment(start, end, trill))
                        }
                    }
                    if (por > 0) {
                        val porStart = middle - por
                        val porEnd = middle + por
                        keySegments.add(
                            KeySegment(
                                start = porStart,
                                end = porEnd,
                                key = prev.key.toDouble(),
                                targetKey = next.key.toDouble(),
                                interpolate = true,
                                startSecs = porStart,
                                endSecs = porEnd,
                            ),
                        )
                    }
                    (prev.trill ?: defaultTrill)?.let { trill ->
                        val start = prevStart + trill.pos
                        val end = (prevEnd + nextStart) / 2
                        if (end > start) vibratoSegments.add(VibratoSegment(start, end, trill))
                    }
                }
            }
        }

        private fun tickToSec(tick: Long): Double = transformer.tickToSec(tick)

        fun semitoneValueAt(seconds: Double): Double? {
            var result: Double? = null
            for (segment in keySegments) {
                if (seconds >= segment.start && seconds < segment.end) {
                    result =
                        if (segment.interpolate) {
                            val ratio = (seconds - segment.startSecs) / (segment.endSecs - segment.startSecs)
                            segment.key + (segment.targetKey - segment.key) * (1 - cos(ratio * PI)) / 2
                        } else {
                            segment.key
                        }
                }
            }
            if (result == null) return null
            var vibratoValue: Double? = null
            var vibratoSegment: VibratoSegment? = null
            for (segment in vibratoSegments) {
                if (seconds >= segment.start && seconds <= segment.end) {
                    vibratoSegment = segment
                    vibratoValue =
                        sin(PI * (2 * (seconds - segment.start) * segment.trill.frequency + segment.trill.phase)) *
                        segment.trill.amplitude
                }
            }
            if (vibratoValue != null && vibratoSegment != null) {
                val segment = vibratoSegment
                val length = segment.end - segment.start
                val coef =
                    if (length < por * 2) {
                        val half = length / 2
                        val middle = (segment.start + segment.end) / 2
                        if (seconds < middle) {
                            if (half <= 0) 0.0 else 1 - cos(PI * 0.5 * (seconds - segment.start) / half)
                        } else {
                            if (half <= 0) 0.0 else 1 - cos(PI * 0.5 * (segment.end - seconds) / half)
                        }
                    } else {
                        when {
                            seconds < segment.start + por ->
                                1 - cos(PI * 0.5 * (seconds - segment.start) / por)
                            seconds <= segment.end - por -> 1.0
                            else -> 1 - cos(PI * 0.5 * (segment.end - seconds) / por)
                        }
                    }
                result += vibratoValue * coef
            }
            return result
        }
    }

    suspend fun generate(project: Project): ExportResult {
        val timeSignatures =
            project.timeSignatures.sortedBy { it.measurePosition }.ifEmpty { listOf(TimeSignature.default) }
        val firstBarLength = barLength(timeSignatures.first())
        val transformer = project.tempos.toTickTimeTransformer()
        val tempos = skipTempoList(project.tempos, firstBarLength)
        val noteTracks = project.tracks
        val maxDuration =
            noteTracks
                .flatMap { track -> track.notes }
                .maxOfOrNull { it.tickOff }
                ?: 0L
        val vspxDuration =
            (
                ceil(maxOf(maxDuration - VSPX_BASE_DURATION, 0L).toDouble() / VSPX_DURATION_STEP) *
                    VSPX_DURATION_STEP
            ).toLong() + VSPX_BASE_DURATION
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n")
        out.append("<VSPX>\n")
        out.append("  <Version>Beta0.0.0</Version>\n")
        out.append("  <Project>\n")
        out.append("    <SamplesPerSec>44100</SamplesPerSec>\n")
        out.append("    <Resolution>1920</Resolution>\n")
        out.append("    <Duration>").append(vspxDuration).append("</Duration>\n")
        out.append("    <DefaultTrill>\n")
        out.append("      <pos>0.25</pos>\n")
        out.append("      <amplitude>0</amplitude>\n")
        out.append("      <frequency>5.5</frequency>\n")
        out.append("      <phase>0</phase>\n")
        out.append("    </DefaultTrill>\n")
        tempos.forEach { tempo ->
            out.append("    <Tempo>\n")
            out.append("      <pos>").append(tempo.tickPosition).append("</pos>\n")
            out.append("      <bpm>").append(formatNumber(tempo.bpm)).append("</bpm>\n")
            out.append("    </Tempo>\n")
        }
        timeSignatures.forEach { signature ->
            out.append("    <Beat>\n")
            out.append("      <barIndex>").append(signature.measurePosition).append("</barIndex>\n")
            out.append("      <beatPerBar>").append(signature.numerator).append("</beatPerBar>\n")
            out.append("      <barDivide>").append(signature.denominator).append("</barDivide>\n")
            out.append("    </Beat>\n")
        }
        noteTracks.forEach { track ->
            val localNotes =
                track.notes.map { LocalNote(it.tickOn, it.tickOff, it.key) }
            val baseCurve = BasePitchCurve(localNotes, null, DEFAULT_POR, transformer)
            val pitPoints = generatePitchPoints(track, baseCurve, transformer)
            out.append("    <NoteTrack>\n")
            out.append("      <Name>").append(escapeXml(track.name)).append("</Name>\n")
            out.append("      <Pan>0</Pan>\n")
            out.append("      <Gain>0</Gain>\n")
            out.append("      <IsMute>False</IsMute>\n")
            out.append("      <IsSolo>False</IsSolo>\n")
            out.append("      <Singer></Singer>\n")
            out.append("      <LSD></LSD>\n")
            out.append("      <DefaultParameter>\n")
            out.append("        <dyn>128</dyn>\n")
            out.append("        <str>128</str>\n")
            out.append("        <bri>128</bri>\n")
            out.append("        <voc>255</voc>\n")
            out.append("        <bre>128</bre>\n")
            out.append("        <gen>128</gen>\n")
            out.append("        <gwl>0</gwl>\n")
            out.append("        <xsy>0</xsy>\n")
            out.append("      </DefaultParameter>\n")
            out.append("      <por>0.07</por>\n")
            track.notes.forEach { note ->
                out.append("      <Note>\n")
                out.append("        <pitch>").append(midiToNote(note.key)).append("</pitch>\n")
                out.append("        <pos>").append(note.tickOn).append("</pos>\n")
                out.append("        <duration>").append(note.length).append("</duration>\n")
                out
                    .append("        <lyric>")
                    .append(escapeXml(note.lyric.ifEmpty { note.phoneme.orEmpty() }))
                    .append("</lyric>\n")
                out.append("        <Syllable></Syllable>\n")
                out.append("      </Note>\n")
            }
            out.append("      <Parameter>\n")
            pitPoints.forEach { (time, value) ->
                out.append("        <P>\n")
                out.append("          <t>").append(time).append("</t>\n")
                out.append("          <v>").append(value).append("</v>\n")
                out.append("        </P>\n")
            }
            out.append("      </Parameter>\n")
            out.append("    </NoteTrack>\n")
        }
        out.append("  </Project>\n")
        out.append("</VSPX>\n")
        val blob = Blob(arrayOf(out.toString()), BlobPropertyBag("application/octet-stream"))
        return ExportResult(blob, Format.Vspx.getFileName(project.name), listOf())
    }

    private data class PitPoint(
        val time: Long,
        val value: Int,
    )

    private fun generatePitchPoints(
        track: Track,
        baseCurve: BasePitchCurve,
        transformer: TickTimeTransformer,
    ): List<PitPoint> {
        val pitch = track.pitch ?: return listOf()
        val data = if (pitch.isAbsolute) pitch.data else return listOf()
        val result = mutableListOf<PitPoint>()
        var prevPoint: PitPoint? = null
        for ((tick, value) in data) {
            if (value == null || value <= 0) {
                prevPoint = null
                continue
            }
            val curTick = tick
            val curSecs = transformer.tickToSec(curTick)
            val baseKey = baseCurve.semitoneValueAt(curSecs)
            if (baseKey == null) {
                prevPoint = null
                continue
            }
            val curValue = ((value - baseKey) * 100).roundToInt()
            val prev = prevPoint
            if (prev != null) {
                if (curTick > prev.time) {
                    for (i in (prev.time + 1) until curTick) {
                        val ratio = (i - prev.time).toDouble() / (curTick - prev.time)
                        val interpolated = prev.value + (curValue - prev.value) * ratio
                        result.add(PitPoint(i, interpolated.roundToInt()))
                    }
                }
            } else {
                result.add(PitPoint(curTick, curValue))
            }
            prevPoint = result.lastOrNull()
        }
        return result
    }

    private fun skipTempoList(
        tempos: List<Tempo>,
        skipTicks: Long,
    ): List<Tempo> {
        val sorted = tempos.sortedBy { it.tickPosition }
        val result =
            sorted
                .filter { it.tickPosition >= skipTicks }
                .map {
                    it.copy(tickPosition = it.tickPosition - skipTicks)
                }.toMutableList()
        if (result.isEmpty() || result.first().tickPosition > 0) {
            val lastIndex = sorted.indexOfLast { it.tickPosition <= skipTicks }
            val tempo =
                when {
                    lastIndex >= 0 -> sorted[lastIndex].copy(tickPosition = 0)
                    sorted.isEmpty() -> Tempo.default
                    else -> sorted.first().copy(tickPosition = 0)
                }
            result.add(0, tempo)
        }
        return result
    }

    private fun barLength(timeSignature: TimeSignature): Long =
        (TICKS_IN_BEAT * 4.0 * timeSignature.numerator / timeSignature.denominator).roundToLong()

    private fun noteToMidi(note: String): Int? {
        val match = Regex("^([A-Ga-g])([#b!]*)([+-]?\\d+)?$").find(note.trim()) ?: return null
        val pitch =
            when (match.groupValues[1].uppercase()) {
                "C" -> 0
                "D" -> 2
                "E" -> 4
                "F" -> 5
                "G" -> 7
                "A" -> 9
                "B" -> 11
                else -> return null
            }
        val accidental =
            match.groupValues[2].fold(0) { acc, ch ->
                acc +
                    when (ch) {
                        '#' -> 1
                        'b', '!' -> -1
                        else -> 0
                    }
            }
        val octave = match.groupValues[3].toIntOrNull() ?: 0
        return KEY_IN_OCTAVE * (octave + 1) + pitch + accidental
    }

    private fun midiToNote(midi: Int): String {
        val octave = floor(midi / KEY_IN_OCTAVE.toDouble()).toInt() - 1
        return "${noteNames[((midi % KEY_IN_OCTAVE) + KEY_IN_OCTAVE) % KEY_IN_OCTAVE]}$octave"
    }

    private fun formatNumber(value: Double): String =
        if (value == floor(value)) value.toLong().toString() else value.toString()

    private fun escapeXml(text: String): String =
        text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun Element.children(): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) ?: continue
            if (node.nodeType.toInt() == 1) {
                result.add(node as Element)
            }
        }
        return result
    }

    private fun Element.children(tag: String): List<Element> =
        children().filter { it.tagName.equals(tag, ignoreCase = true) || it.localName?.equals(tag, true) == true }

    private fun Element.child(tag: String): Element? = children(tag).firstOrNull()

    private fun Element.childText(tag: String): String? = child(tag)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
}
