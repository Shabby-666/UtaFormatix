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
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.process.lyrics.chinese.toPinyinSyllables
import core.process.resetTimeAxis
import core.util.nameWithoutExtension
import core.util.readText
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.ceil

/**
 * NIAONiao project file (.nn), ported from LibreSVIP's `nn` plugin.
 *
 * The file is a line-based text format.
 */
object Nn {
    private const val VERSION = 19
    private const val KEY_SUM = 83
    private const val DEFAULT_POINT_COUNT = 100
    private const val DEFAULT_POINT_VALUE = 50

    private data class NnPoints(
        val pointCount: Int = DEFAULT_POINT_COUNT,
        val points: List<Int> = List(DEFAULT_POINT_COUNT) { DEFAULT_POINT_VALUE },
    )

    private data class NnNote(
        val lyric: String,
        val pronunciation: String,
        val start: Long,
        val duration: Long,
        val key: Int,
        val pitch: NnPoints = NnPoints(),
        val pitchBendSensitivity: Int = 1,
    )

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val lines = file.readText().split(Regex("\r?\n"))
        var lineIndex = 0
        val infoLine =
            lines.getOrNull(lineIndex++)?.trim()?.split(Regex("\\s+"))
                ?: throw IllegalFileException.IllegalNnFile()
        val tempo = infoLine.getOrNull(0)?.toDoubleOrNull() ?: throw IllegalFileException.IllegalNnFile()
        val numerator = infoLine.getOrNull(1)?.toIntOrNull() ?: 4
        val denominator = infoLine.getOrNull(2)?.toIntOrNull() ?: 4
        val version = infoLine.getOrNull(4)?.toIntOrNull() ?: VERSION
        val noteCount =
            lines.getOrNull(lineIndex++)?.trim()?.toIntOrNull() ?: throw IllegalFileException.IllegalNnFile()
        val lengthMultiplier = if (version == 19) 60L else 30L
        val nnNotes = mutableListOf<NnNote>()
        while (nnNotes.size < noteCount && lineIndex < lines.size) {
            val line = lines[lineIndex++]
            if (line.isBlank()) continue
            nnNotes.add(parseNoteLine(line))
        }
        val notes =
            nnNotes.mapIndexed { index, nnNote ->
                Note(
                    id = index,
                    key = KEY_SUM - nnNote.key,
                    lyric = nnNote.lyric.ifEmpty { DEFAULT_LYRIC },
                    tickOn = nnNote.start * lengthMultiplier,
                    tickOff = (nnNote.start + nnNote.duration) * lengthMultiplier,
                )
            }
        return Project(
            format = Format.Nn,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks =
                listOf(
                    Track(id = 0, name = "Track 1", notes = notes, pitch = parsePitch(nnNotes, lengthMultiplier)),
                ),
            timeSignatures = listOf(TimeSignature(0, numerator, denominator)),
            tempos = listOf(Tempo(0, tempo)),
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parseNoteLine(line: String): NnNote {
        val tokens = line.trimStart(' ').split(Regex("\\s+"))

        fun token(index: Int): String = tokens.getOrNull(index) ?: throw IllegalFileException.IllegalNnFile()
        val lyric = token(0)
        val pronunciation = token(1)
        val start = token(2).toLongOrNull() ?: throw IllegalFileException.IllegalNnFile()
        val duration = token(3).toLongOrNull() ?: throw IllegalFileException.IllegalNnFile()
        val key = token(4).toIntOrNull() ?: throw IllegalFileException.IllegalNnFile()
        // tokens 5..10: cle, vel, por, vibrato length/depth/rate - not mapped for now
        // The points may be separated by ", " or "," without spaces, so flatten the rest.
        val numbers =
            tokens
                .drop(11)
                .joinToString(" ")
                .split(Regex("[,\\s]+"))
                .filter { it.isNotEmpty() }
        var numberIndex = 0

        fun nextNumber(): Int =
            numbers.getOrNull(numberIndex++)?.toIntOrNull() ?: throw IllegalFileException.IllegalNnFile()

        fun readPoints(): NnPoints {
            val count = nextNumber()
            val values = List(count) { nextNumber() }
            return NnPoints(count, values)
        }
        readPoints() // dynamics - not mapped for now
        val pitch = readPoints()
        val pitchBendSensitivity = nextNumber()
        return NnNote(
            lyric = lyric,
            pronunciation = pronunciation,
            start = start,
            duration = duration,
            key = key,
            pitch = pitch,
            pitchBendSensitivity = pitchBendSensitivity,
        )
    }

    private fun parsePitch(
        nnNotes: List<NnNote>,
        lengthMultiplier: Long,
    ): Pitch? {
        val data = mutableListOf<Pair<Long, Double?>>()
        for (nnNote in nnNotes) {
            if (nnNote.pitch.pointCount <= 0 || nnNote.pitch.points.all { it == DEFAULT_POINT_VALUE }) continue
            val startTick = nnNote.start * lengthMultiplier
            val endTick = (nnNote.start + nnNote.duration) * lengthMultiplier
            val step = nnNote.duration * lengthMultiplier.toDouble() / (nnNote.pitch.pointCount - 1)
            val pbs = nnNote.pitchBendSensitivity + 1
            val key = KEY_SUM - nnNote.key
            data.add((startTick - 5) to null)
            for (i in 0 until nnNote.pitch.pointCount) {
                val tick = (nnNote.start * lengthMultiplier + i * step).toLong()
                val value = (nnNote.pitch.points[i] - DEFAULT_POINT_VALUE).toDouble() / DEFAULT_POINT_VALUE * pbs + key
                data.add(tick to value)
            }
            data.add((endTick + 5) to null)
        }
        if (data.isEmpty()) return null
        return Pitch(data = data.sortedBy { it.first }, isAbsolute = true)
    }

    suspend fun generate(
        project: Project,
        tempo: Double = DEFAULT_BPM,
    ): ExportResult {
        // This format supports a single tempo only.
        val target = project.takeUnless { it.tempos.size == 1 }?.resetTimeAxis(tempo) ?: project
        val track = target.tracks.firstOrNull { it.notes.isNotEmpty() } ?: target.tracks.firstOrNull()
        val timeSignature = target.timeSignatures.firstOrNull() ?: TimeSignature.default
        val bpm = target.tempos.firstOrNull()?.bpm ?: DEFAULT_BPM
        val notes =
            track?.notes.orEmpty().map {
                NnNote(
                    lyric = it.lyric,
                    pronunciation = it.phoneme ?: it.lyric.toPinyinSyllables(),
                    start = it.tickOn / LENGTH_MULTIPLIER,
                    duration = it.length / LENGTH_MULTIPLIER,
                    key = KEY_SUM - it.key,
                )
            }
        val barCount =
            if (notes.isEmpty()) {
                0
            } else {
                ceil(
                    (notes.last().start + notes.last().duration).toDouble() * LENGTH_MULTIPLIER /
                        timeSignature.ticksInMeasure,
                ).toInt()
            }
        val content =
            buildString {
                appendLine("$bpm ${timeSignature.numerator} ${timeSignature.denominator} $barCount $VERSION 0 0 0 0 0")
                appendLine(notes.size)
                notes.forEach { note ->
                    appendLine(
                        " ${note.lyric} ${note.pronunciation} ${note.start} ${note.duration} ${note.key} " +
                            "0 50 0 0 0 0 " +
                            "${note.pitch.pointCount},${note.pitch.points.joinToString(",")} " +
                            "${note.pitch.pointCount},${note.pitch.points.joinToString(",")} " +
                            "${note.pitchBendSensitivity}",
                    )
                }
            }
        val blob = Blob(arrayOf(content), BlobPropertyBag("text/plain"))
        return ExportResult(blob, Format.Nn.getFileName(project.name), listOf())
    }

    private const val LENGTH_MULTIPLIER = 60L
}
