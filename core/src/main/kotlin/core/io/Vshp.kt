package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_LYRIC
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.process.pitch.toTickTimeTransformer
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.DataView
import org.w3c.files.File
import kotlin.math.roundToLong

/**
 * VocalShifter project file (.vshp), ported from LibreSVIP's `vshp` plugin (import only).
 */
object Vshp {
    private const val DEFAULT_CHINESE_LYRIC = "la"
    private const val TICKS_PER_SECOND_RATE = 25.0

    private class BinaryReader(
        private val buffer: ArrayBuffer,
    ) {
        private val view = DataView(buffer)
        var index = 0
            private set

        fun skip(length: Int) {
            index += length
        }

        fun readInt32(): Int = view.getInt32(index, littleEndian = true).also { index += 4 }

        fun readUInt16(): Int =
            view
                .getUint16(index, littleEndian = true)
                .toInt()
                .and(0xFFFF)
                .also { index += 2 }

        fun readFloat64(): Double = view.getFloat64(index, littleEndian = true).also { index += 8 }

        fun readBytes(length: Int): Array<Byte> {
            val result = Array(length) { view.getUint8(index + it) }
            index += length
            return result
        }

        fun readMagic(expected: String) {
            val actual = readBytes(expected.length).map { it.toInt().toChar() }.joinToString("")
            if (actual != expected) throw IllegalFileException.IllegalVshpFile()
        }
    }

    private data class VsNote(
        val start: Long,
        val length: Long,
        val pitch: Int,
    )

    private data class VsLabel(
        val start: Long,
        val end: Long,
        val name: String,
    )

    private data class VsPattern(
        val sampleRate: Long,
        val pointsPerSecond: Long,
        val points: List<Int>,
        val notes: List<VsNote>,
        val labels: List<VsLabel>,
    )

    private data class VsPatternMeta(
        val pathAndExt: String,
        val trackNum: Int,
        val offsetAdd: Int,
        val offset: Double,
    )

    private fun Array<Byte>.decodeText(): String {
        val codes = map { it.toInt() and 0xFF }.takeWhile { it != 0 }
        val bytes = ByteArray(codes.size) { codes[it].toByte() }
        return runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrElse { bytes.decodeToString() }
    }

    private fun String.fileStem(): String = substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val reader = BinaryReader(file.readAsArrayBuffer())
        try {
            reader.readMagic("VSPD")
            reader.skip(8) // version
            reader.readInt32() // size
            reader.readMagic("PRJP")
            reader.readInt32() // size
            val trackCount = reader.readInt32()
            val patternCount = reader.readInt32()
            reader.skip(4 * 3) // save option, vslib version, sample rate
            val numerator = reader.readInt32()
            val denominator = reader.readInt32()
            reader.skip(4) // padding
            val tempo = reader.readFloat64()
            reader.skip(8 + 4 * 3 + 196) // master volume, float flag, bit depth, channels, reserved
            val trackNames =
                List(trackCount) {
                    reader.readMagic("TRKP")
                    reader.readInt32() // size
                    val name = reader.readBytes(64).decodeText()
                    reader.skip(8 * 2) // volume, pan
                    reader.skip(4 * 2) // mute, solo
                    reader.skip(4 * 5 + 148) // sel flag, color, invert, morphing group, option, reserved
                    name
                }
            val patternMetas =
                List(patternCount) {
                    reader.readMagic("ITMP")
                    reader.readInt32() // size
                    val pathAndExt = reader.readBytes(256).decodeText()
                    reader.skip(4 * 2) // id, sel flag
                    val trackNum = reader.readInt32()
                    val offsetAdd = reader.readInt32()
                    val offset = reader.readFloat64()
                    reader.skip(8 * 2) // measure offset, a4 frequency
                    reader.skip(4 * 2) // key, tune
                    reader.skip(12) // user tune
                    reader.skip(4) // base frequency key, scale
                    reader.skip(8) // base frequency
                    reader.skip(1 + 3) // key type, padding
                    reader.skip(4) // option
                    reader.skip(176) // reserved
                    VsPatternMeta(pathAndExt, trackNum, offsetAdd, offset)
                }
            val patterns = List(patternCount) { parsePattern(reader) }
            val tempos = listOf(Tempo(0, tempo))
            val transformer = tempos.toTickTimeTransformer()
            val tickRate = tempo / TICKS_PER_SECOND_RATE
            val tracks =
                patterns.mapIndexed { index, pattern ->
                    val meta = patternMetas[index]
                    val trackName = trackNames.getOrNull(meta.trackNum)
                    val offsetSecs = (meta.offsetAdd + meta.offset) / pattern.sampleRate.coerceAtLeast(1).toDouble()
                    val offsetTick = transformer.secToTick(offsetSecs)
                    val notes =
                        if (pattern.labels.isNotEmpty()) {
                            pattern.labels.mapIndexed { noteIndex, label ->
                                val target =
                                    pattern.notes.firstOrNull {
                                        label.start >= it.start && label.start <= it.start + it.length
                                    }
                                Note(
                                    id = noteIndex,
                                    key = target?.let { it.pitch / 100 } ?: 60,
                                    lyric = label.name.ifEmpty { DEFAULT_LYRIC },
                                    tickOn = offsetTick + (label.start * tickRate).roundToLong(),
                                    tickOff = offsetTick + (label.end * tickRate).roundToLong(),
                                )
                            }
                        } else {
                            pattern.notes.mapIndexed { noteIndex, note ->
                                Note(
                                    id = noteIndex,
                                    key = note.pitch / 100,
                                    lyric = DEFAULT_CHINESE_LYRIC,
                                    tickOn = offsetTick + (note.start * tickRate).roundToLong(),
                                    tickOff = offsetTick + ((note.start + note.length) * tickRate).roundToLong(),
                                )
                            }
                        }
                    Track(
                        id = index,
                        name = trackName?.ifEmpty { null } ?: meta.pathAndExt.fileStem(),
                        notes = notes,
                        pitch = parsePitch(pattern, offsetSecs, transformer),
                    )
                }
            return Project(
                format = Format.Vshp,
                inputFiles = listOf(file),
                name = file.nameWithoutExtension,
                tracks = tracks,
                timeSignatures = listOf(TimeSignature(0, numerator.coerceAtLeast(1), denominator.coerceAtLeast(1))),
                tempos = tempos,
                measurePrefix = 0,
                importWarnings = listOf(),
            )
        } catch (e: IllegalFileException) {
            throw e
        } catch (e: Throwable) {
            throw IllegalFileException.IllegalVshpFile()
        }
    }

    private fun parsePattern(reader: BinaryReader): VsPattern {
        reader.readMagic("ITMD")
        reader.readInt32() // size
        reader.readMagic("Itmp")
        reader.readInt32() // header size
        reader.readInt32() // sample count
        val sampleRate = reader.readInt32().toLong()
        reader.skip(4) // channels
        reader.skip(4) // pattern type
        val pointsPerSecond = reader.readInt32().toLong()
        val pointsCount = reader.readInt32()
        reader.skip(4) // time count
        reader.skip(4 + 2 * 3 + 10) // analyze params
        reader.skip(2 + 2 + 2 + 2 + 2 + 2) // synth mode, thresholds and paddings
        reader.skip(4 + 4 + 4) // synth option, fade in, fade out
        reader.skip(56) // padding
        reader.skip(2) // spectrum key min
        val spectrumKeyScale = reader.readUInt16()
        val spectrumPointsDensity = reader.readUInt16()
        reader.skip(2) // spectrum points per group
        val spectrumPointsCount = reader.readInt32()
        reader.skip(2 + 2) // spectrum unknown, padding
        val notesCount = reader.readInt32()
        val labelCount = reader.readInt32()
        reader.skip(8) // padding
        reader.skip(2 * 16 * 3) // eq1, eq2, heq
        val points =
            List(pointsCount) {
                reader.readMagic("Ctrp")
                reader.readInt32() // size
                reader.skip(2 * 4) // pitch analyze
                reader.skip(2 * 4) // wave
                reader.skip(2 * 2) // fix original, fix edited
                reader.skip(2) // original pitch
                val pitch = reader.readUInt16()
                reader.skip(2 * 4) // formant, breath, brightness, clearness
                reader.skip(8 * 6) // original/edited dynamics, volume, pan and their deviations
                reader.skip(2 * 2 + 12) // unknown, heq, padding
                pitch
            }
        repeat(2) {
            reader.readMagic("Time")
            reader.readInt32()
            reader.skip(8 * 2)
        }
        if (spectrumPointsCount > 0) {
            reader.readMagic("Spct")
            reader.readInt32()
            reader.skip(2 * spectrumPointsCount * spectrumPointsDensity * spectrumKeyScale)
        }
        reader.readMagic("Note")
        reader.readInt32()
        val notes =
            List(notesCount) {
                VsNote(
                    start = reader.readInt32().toLong(),
                    length = reader.readInt32().toLong(),
                    pitch = reader.readUInt16(),
                )
            }
        val labels =
            if (labelCount > 0) {
                reader.readMagic("Labl")
                reader.readInt32()
                List(labelCount) {
                    val start = reader.readInt32().toLong()
                    val end = reader.readInt32().toLong()
                    reader.skip(1 + 23)
                    VsLabel(start, end, reader.readBytes(64).decodeText())
                }
            } else {
                listOf()
            }
        return VsPattern(sampleRate, pointsPerSecond, points, notes, labels)
    }

    private fun parsePitch(
        pattern: VsPattern,
        offsetSecs: Double,
        transformer: core.process.pitch.TickTimeTransformer,
    ): Pitch? {
        if (pattern.pointsPerSecond <= 0) return null
        val stepSecs = 1.0 / pattern.pointsPerSecond
        val data = mutableListOf<Pair<Long, Double?>>()
        var hasPitch = false
        pattern.points.forEachIndexed { index, point ->
            val tick = transformer.secToTick(offsetSecs + index * stepSecs)
            if (point != 0) {
                if (!hasPitch) {
                    data.add(tick to null)
                    hasPitch = true
                }
                data.add(tick to point / 100.0)
            } else if (hasPitch) {
                data.add(tick to null)
                hasPitch = false
            }
        }
        return data.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) }
    }
}
