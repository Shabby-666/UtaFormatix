package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.ExportNotification
import core.model.ExportResult
import core.model.Feature
import core.model.FeatureConfig
import core.model.Format
import core.model.ImportParams
import core.model.ImportWarning
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.contains
import core.process.pitch.TickTimeTransformer
import core.process.pitch.getAbsoluteData
import core.process.pitch.toTickTimeTransformer
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.DataView
import org.khronos.webgl.Uint8Array
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * VX-β project file (.vxf), ported from LibreSVIP's `vxf` plugin.
 *
 * The container is a binary SMF-like format with 32-bit big-endian words.
 */
object Vxf {
    private const val BASE_DCTPQ = 0x30
    private const val BASE_DELTA_TICKS = 0x40
    private const val BASE_START_PITCH = 0x4090
    private const val BASE_END_PITCH = 0x4080
    private const val TICKS_PER_BEAT = TICKS_IN_BEAT
    private const val DEFAULT_LYRIC = "l-aa"
    private const val PITCH_FRAME_SECOND = 0.005

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Serializable
    private data class VxPitchPoint(
        val pitch: Double = 0.0,
        val position: Int = 0,
        val applicable: Boolean = true,
    )

    @Serializable
    private data class VxTimeBasedPitchSequence(
        @SerialName("timeFramePeriodSeconds") val timeFramePeriodSeconds: Double = PITCH_FRAME_SECOND,
        @SerialName("numFramesOverallSequence") val numFramesOverallSequence: Int = 0,
        @SerialName("pitchSequence") val pitchSequence: List<VxPitchPoint> = listOf(),
    )

    @Serializable
    private data class VxPitchData(
        @SerialName("TimeBasedPitchSequence")
        val timeBasedPitchSequence: VxTimeBasedPitchSequence = VxTimeBasedPitchSequence(),
    )

    private data class RawEvent(
        var time: Long,
        val type: String,
        val tempo: Double = 0.0,
        val numerator: Int = 4,
        val denominator: Int = 4,
        val seqStat: Int = 0,
        val seqNum: Int = 0,
        val text: String = "",
        val note: Int = 0,
    )

    private data class RawTrack(
        val title: String,
        val events: MutableList<RawEvent>,
    )

    private class BinaryReader(
        buffer: ArrayBuffer,
    ) {
        private val view = DataView(buffer)
        var index = 0
            private set

        val remaining get() = view.byteLength - index

        fun readUInt8(): Int = view.getUint8(index++).toInt() and 0xFF

        fun readUInt16(): Int = (readUInt8() shl 8) or readUInt8()

        fun readInt32(): Int = (readUInt8() shl 24) or (readUInt8() shl 16) or (readUInt8() shl 8) or readUInt8()

        fun readUInt32(): Long = readInt32().toLong() and 0xFFFFFFFFL

        fun readBytes(length: Int): ByteArray {
            if (length < 0 || index + length > view.byteLength) throw IllegalFileException.IllegalVxfFile()
            val result = ByteArray(length) { view.getUint8(index + it).toByte() }
            index += length
            return result
        }

        fun peekBytes(length: Int): ByteArray {
            val start = index
            val result = readBytes(length)
            index = start
            return result
        }

        fun skip(length: Int) {
            if (length < 0 || index + length > view.byteLength) throw IllegalFileException.IllegalVxfFile()
            index += length
        }
    }

    private fun ByteArray.decodePaddedUtf8(): String {
        val end = indexOf(0).takeIf { it >= 0 } ?: size
        return copyOfRange(0, end).decodeToString()
    }

    private fun ByteArray.decodePaddedAscii(): String {
        val end = indexOf(0).takeIf { it >= 0 } ?: size
        return copyOfRange(0, end).decodeToString()
    }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val reader = BinaryReader(file.readAsArrayBuffer())
        try {
            val magic = reader.readBytes(8).decodeToString()
            if (magic != "SMF2CLIP") throw IllegalFileException.IllegalVxfFile()
            val ticksPerBeat = (reader.readUInt32() - (BASE_DCTPQ shl 16)).toInt()
            if (ticksPerBeat <= 0) throw IllegalFileException.IllegalVxfFile()
            val tickRate = TICKS_IN_BEAT.toDouble() / ticksPerBeat
            val rawTracks = mutableListOf<RawTrack>()
            while (reader.remaining > 0) {
                rawTracks.add(parseTrack(reader))
            }
            rawTracks.forEach { track ->
                var tick = 0L
                track.events.forEach { event ->
                    tick += event.time
                    event.time = tick
                }
            }
            val warnings = mutableListOf<ImportWarning>()
            val tempos = parseTempos(rawTracks, tickRate, warnings)
            val timeSignatures =
                rawTracks
                    .firstOrNull()
                    ?.let { parseTimeSignatures(it, ticksPerBeat) }
                    .orEmpty()
                    .ifEmpty { listOf(TimeSignature.default) }
            val tracks =
                rawTracks.mapIndexed { index, rawTrack ->
                    parseTrackModel(index, rawTrack, tickRate, params, tempos)
                }
            return Project(
                format = Format.Vxf,
                inputFiles = listOf(file),
                name = file.nameWithoutExtension,
                tracks = tracks,
                timeSignatures = timeSignatures,
                tempos = tempos,
                measurePrefix = 0,
                importWarnings = warnings,
            )
        } catch (e: IllegalFileException) {
            throw e
        } catch (e: Throwable) {
            throw IllegalFileException.IllegalVxfFile()
        }
    }

    private fun parseTrack(reader: BinaryReader): RawTrack {
        val title = StringBuilder()
        // 16-byte title records: d0 seq_stat 01 03 + 12-byte padded UTF-8.
        while (reader.remaining >= 16) {
            val first = reader.peekBytes(4)
            if (first[0] == 0xD0.toByte() && first[2] == 0x01.toByte() && first[3] == 0x03.toByte()) {
                reader.skip(1)
                reader.readUInt8() // seq_stat
                reader.skip(2) // magic
                title.append(reader.readBytes(12).decodePaddedUtf8())
            } else {
                break
            }
        }
        // start_of_clip: f0 20 00 00 + 12 zero bytes
        val startMagic = reader.readBytes(4)
        if (!startMagic.contentEquals(byteArrayOf(0xF0.toByte(), 0x20, 0, 0))) {
            throw IllegalFileException.IllegalVxfFile()
        }
        reader.skip(12)
        val events = mutableListOf<RawEvent>()
        while (reader.remaining >= 16) {
            val next = reader.peekBytes(4)
            if (next.contentEquals(byteArrayOf(0xF0.toByte(), 0x21, 0, 0))) {
                reader.skip(16)
                return RawTrack(title.toString(), events)
            }
            val time = reader.readUInt32() - (BASE_DELTA_TICKS shl 16)
            val word = reader.peekBytes(4)
            events.add(parseEvent(reader, time, word))
        }
        throw IllegalFileException.IllegalVxfFile()
    }

    private fun parseEvent(
        reader: BinaryReader,
        time: Long,
        word: ByteArray,
    ): RawEvent {
        val u = word.map { it.toInt() and 0xFF }
        // Tempo / time signature: d0 10 00 00 / d0 10 00 01
        if (u[0] == 0xD0 && u[1] == 0x10 && u[2] == 0x00) {
            reader.skip(4)
            return if (u[3] == 0x00) {
                val rawTempo = reader.readUInt32()
                reader.skip(8)
                if (rawTempo == 0L) throw IllegalFileException.IllegalVxfFile()
                RawEvent(time = time, type = "set_tempo", tempo = 1705032600.0 / rawTempo)
            } else {
                val numerator = reader.readUInt8()
                val denominator = 1 shl reader.readUInt8()
                reader.skip(10)
                RawEvent(time = time, type = "time_signature", numerator = numerator, denominator = denominator)
            }
        }
        // Lyrics: d0 seq_stat 01 50
        if (u[0] == 0xD0 && u[2] == 0x01 && u[3] == 0x50) {
            val header = reader.readBytes(4)
            val seqStat = header[1].toInt() and 0xFF
            val level = (seqStat - 16) / 64
            return if (level <= 1) {
                val seqNum = reader.readUInt16()
                val text = reader.readBytes(10).decodePaddedAscii()
                RawEvent(time = time, type = "lyrics", seqStat = seqStat, seqNum = seqNum, text = text)
            } else {
                val text = reader.readBytes(12).decodePaddedAscii()
                RawEvent(time = time, type = "lyrics", seqStat = seqStat, text = text)
            }
        }
        // Metadata: d0 seq_stat 01 51
        if (u[0] == 0xD0 && u[2] == 0x01 && u[3] == 0x51) {
            reader.skip(4)
            val text = reader.readBytes(12).decodePaddedUtf8()
            return RawEvent(time = time, type = "metadata", text = text)
        }
        // Note on / off
        val high = ((u[0] shl 8) or u[1]) and 0xFFFF
        if (high == BASE_START_PITCH || high == BASE_END_PITCH) {
            reader.skip(4)
            val raw = ((u[0] shl 24) or (u[1] shl 16) or (u[2] shl 8) or u[3])
            val base = if (high == BASE_START_PITCH) BASE_START_PITCH shl 16 else BASE_END_PITCH shl 16
            val note = (raw - base) shr 8
            reader.skip(4) // velocity + data
            return RawEvent(
                time = time,
                type = if (high == BASE_START_PITCH) "note_on" else "note_off",
                note = note,
            )
        }
        throw IllegalFileException.IllegalVxfFile()
    }

    private fun parseTempos(
        tracks: List<RawTrack>,
        tickRate: Double,
        warnings: MutableList<ImportWarning>,
    ): List<Tempo> {
        val tempos = mutableListOf<Tempo>()
        for (track in tracks) {
            for (event in track.events) {
                if (event.type != "set_tempo") continue
                val bpm = (event.tempo * 1000).roundToLong() / 1000.0
                if (bpm == tempos.lastOrNull()?.bpm) continue
                val tick = (event.time * tickRate).roundToLong()
                tempos.add(Tempo(tick, bpm))
            }
        }
        if (tempos.isEmpty()) {
            warnings.add(ImportWarning.TempoNotFound)
            return listOf(Tempo(0, DEFAULT_BPM))
        }
        return tempos.sortedBy { it.tickPosition }
    }

    private fun parseTimeSignatures(
        masterTrack: RawTrack,
        ticksPerBeat: Int,
    ): List<TimeSignature> {
        val result = mutableListOf<TimeSignature>()
        var prevTicks = 0L
        var measure = 0.0
        for (event in masterTrack.events) {
            if (event.type != "time_signature") continue
            val tick = event.time
            val tickInFullNote =
                if (result.isEmpty()) {
                    4.0 * ticksPerBeat
                } else {
                    val last = result.last()
                    4.0 * ticksPerBeat * last.numerator / last.denominator
                }
            measure += (tick - prevTicks) / tickInFullNote
            result.add(TimeSignature(floor(measure).toInt(), event.numerator, event.denominator))
            prevTicks = tick
        }
        if (result.isEmpty() || result.first().measurePosition > 0) {
            result.add(0, TimeSignature.default)
        }
        return result.distinctBy { it.measurePosition }
    }

    private fun parseTrackModel(
        index: Int,
        rawTrack: RawTrack,
        tickRate: Double,
        params: ImportParams,
        tempos: List<Tempo>,
    ): Track {
        val lyrics = mutableMapOf<Int, String>()
        var prevLyricIndex: Int? = null
        for (event in rawTrack.events) {
            if (event.type != "lyrics") continue
            val level = (event.seqStat - 16) / 64
            when (level) {
                0 -> {
                    lyrics[event.seqNum] = event.text
                    prevLyricIndex = null
                }
                1 -> {
                    lyrics[event.seqNum] = event.text
                    prevLyricIndex = event.seqNum
                }
                2 -> {
                    prevLyricIndex?.let { lyrics[it] = lyrics[it].orEmpty() + event.text }
                }
                3 -> {
                    prevLyricIndex?.let { lyrics[it] = lyrics[it].orEmpty() + event.text }
                    prevLyricIndex = null
                }
            }
        }
        val notes = mutableListOf<Note>()
        var lastNoteOn: RawEvent? = null
        for (event in rawTrack.events) {
            when (event.type) {
                "note_on" -> lastNoteOn = event
                "note_off" -> {
                    val on = lastNoteOn ?: continue
                    val tickOn = (on.time * tickRate).roundToLong()
                    val tickOff = (event.time * tickRate).roundToLong()
                    notes.add(
                        Note(
                            id = notes.size,
                            key = event.note,
                            lyric = lyrics[notes.size].orEmpty().ifEmpty { DEFAULT_LYRIC },
                            tickOn = tickOn,
                            tickOff = tickOff,
                        ),
                    )
                    lastNoteOn = null
                }
            }
        }
        val pitch =
            if (!params.simpleImport) {
                val metadata =
                    rawTrack.events.filter { it.type == "metadata" }.joinToString("") { it.text }
                parsePitch(metadata, tempos)
            } else {
                null
            }
        return Track(
            id = index,
            name = rawTrack.title.ifEmpty { "Track ${index + 1}" },
            notes = notes,
            pitch = pitch,
        )
    }

    private fun parsePitch(
        metadata: String,
        tempos: List<Tempo>,
    ): Pitch? {
        if (metadata.isBlank()) return null
        val sequence =
            runCatching {
                val root =
                    json.parseToJsonElement(metadata) as? kotlinx.serialization.json.JsonObject
                        ?: return@runCatching null
                val element =
                    root["TimeBasedPitchSequence"] ?: root["time_based_pitch_sequence"]
                        ?: return@runCatching null
                json.decodeFromJsonElement(VxTimeBasedPitchSequence.serializer(), element)
            }.getOrNull() ?: return null
        if (sequence.timeFramePeriodSeconds <= 0 || sequence.pitchSequence.isEmpty()) return null
        val transformer = tempos.toTickTimeTransformer()
        val points = mutableListOf<Pair<Long, Double?>>()
        var prevPosition: Int? = null
        for (point in sequence.pitchSequence.sortedBy { it.position }) {
            val secs = point.position * sequence.timeFramePeriodSeconds
            val tick = transformer.secToTick(secs)
            if (prevPosition != null && point.position - prevPosition > 1) {
                if (points.isNotEmpty()) points.add(points.last().first to null)
                points.add(tick to null)
            } else if (points.isEmpty() || points.last().second == null) {
                points.add(tick to null)
            }
            points.add(tick to (point.pitch.toInt() + 6900) / 100.0)
            prevPosition = point.position
        }
        if (points.isNotEmpty()) points.add(points.last().first to null)
        return points.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) }
    }

    private class BinaryWriter {
        val bytes = mutableListOf<Byte>()

        fun writeUInt8(value: Int) {
            bytes.add((value and 0xFF).toByte())
        }

        fun writeUInt16(value: Int) {
            writeUInt8(value ushr 8)
            writeUInt8(value)
        }

        fun writeInt32(value: Int) {
            writeUInt8(value ushr 24)
            writeUInt8(value ushr 16)
            writeUInt8(value ushr 8)
            writeUInt8(value)
        }

        fun writeUInt32(value: Long) {
            writeInt32(value.toInt())
        }

        fun writeBytes(value: ByteArray) {
            value.forEach { bytes.add(it) }
        }

        fun writeAscii(text: String) {
            writeBytes(text.encodeToByteArray())
        }

        fun writePaddedBytes(
            raw: ByteArray,
            length: Int,
        ) {
            for (i in 0 until length) {
                writeUInt8(if (i < raw.size) raw[i].toInt() and 0xFF else 0)
            }
        }

        fun toByteArray(): ByteArray = bytes.toByteArray()
    }

    private data class OutEvent(
        val time: Long,
        val body: ByteArray,
    )

    private data class OutTrack(
        val title: String,
        val events: List<OutEvent>,
    )

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig>,
    ): ExportResult {
        val transformer = project.tempos.toTickTimeTransformer()
        val exportPitch = features.contains(Feature.ConvertPitch)
        val outTracks = mutableListOf<OutTrack>()
        for (track in project.tracks) {
            if (track.notes.isEmpty()) continue
            val events = mutableListOf<OutEvent>()
            val noteBodies = mutableListOf<Pair<Long, ByteArray>>()
            track.notes.forEachIndexed { noteIndex, note ->
                val timeOn = note.tickOn
                val timeOff = note.tickOff
                val lyric =
                    when {
                        note.lyric.all { it.code < 128 } -> note.lyric
                        note.phoneme?.isNotEmpty() == true && note.phoneme.all { it.code < 128 } -> note.phoneme
                        else -> DEFAULT_LYRIC
                    }
                if (lyric.isNotEmpty()) {
                    if (lyric.length <= 10) {
                        val body = BinaryWriter()
                        body.writeUInt8(0xD0)
                        body.writeUInt8(0x10)
                        body.writeUInt8(0x01)
                        body.writeUInt8(0x50)
                        body.writeUInt16(noteIndex)
                        body.writePaddedBytes(lyric.encodeToByteArray(), 10)
                        events.add(OutEvent(0, body.toByteArray()))
                    } else {
                        var offset = 0
                        var chunkIndex = 0
                        while (offset < lyric.length) {
                            val isFirst = chunkIndex == 0
                            val chunkLength = minOf(if (isFirst) 10 else 12, lyric.length - offset)
                            val isLast = offset + chunkLength >= lyric.length
                            val seqStat =
                                when {
                                    isFirst -> 0x50
                                    isLast -> 0xD0
                                    else -> 0x90
                                }
                            val chunk = lyric.substring(offset, offset + chunkLength)
                            val body = BinaryWriter()
                            body.writeUInt8(0xD0)
                            body.writeUInt8(seqStat)
                            body.writeUInt8(0x01)
                            body.writeUInt8(0x50)
                            if (isFirst) body.writeUInt16(noteIndex)
                            body.writePaddedBytes(chunk.encodeToByteArray(), if (isFirst) 10 else 12)
                            events.add(OutEvent(0, body.toByteArray()))
                            offset += chunkLength
                            chunkIndex++
                        }
                    }
                }
                val onBody = BinaryWriter()
                onBody.writeInt32(1 + (note.key shl 8) + (BASE_START_PITCH shl 16))
                onBody.writeUInt16(0x7F)
                onBody.writeUInt16(noteIndex)
                noteBodies.add(timeOn to onBody.toByteArray())
                val offBody = BinaryWriter()
                offBody.writeInt32(1 + (note.key shl 8) + (BASE_END_PITCH shl 16))
                offBody.writeUInt16(0)
                offBody.writeUInt16(0)
                noteBodies.add(timeOff to offBody.toByteArray())
            }
            if (exportPitch) {
                val metadata = generatePitchMetadata(track, transformer)
                if (metadata != null) {
                    // Split by characters to match the reference implementation.
                    val chunks = metadata.chunked(12)
                    chunks.forEachIndexed { index, chunk ->
                        val seqStat =
                            when {
                                chunks.size == 1 -> 0x10
                                index == 0 -> 0x50
                                index == chunks.lastIndex -> 0xD0
                                else -> 0x90
                            }
                        val body = BinaryWriter()
                        body.writeUInt8(0xD0)
                        body.writeUInt8(seqStat)
                        body.writeUInt8(0x01)
                        body.writeUInt8(0x51)
                        body.writePaddedBytes(chunk.encodeToByteArray(), 12)
                        events.add(OutEvent(0, body.toByteArray()))
                    }
                }
            }
            noteBodies.forEach { (time, body) -> events.add(OutEvent(time, body)) }
            // Master events go to the first track.
            if (outTracks.isEmpty()) {
                project.tempos.forEach { tempo ->
                    if (tempo.tickPosition < 0) return@forEach
                    val raw = (1705032600.0 / tempo.bpm).toLong()
                    if (raw <= 0) return@forEach
                    val body = BinaryWriter()
                    body.writeUInt8(0xD0)
                    body.writeUInt8(0x10)
                    body.writeUInt8(0x00)
                    body.writeUInt8(0x00)
                    body.writeUInt32(raw)
                    repeat(8) { body.writeUInt8(0) }
                    events.add(OutEvent(tempo.tickPosition, body.toByteArray()))
                }
                var prevTicks = 0L
                var prevTs: TimeSignature? = null
                project.timeSignatures.forEach { timeSignature ->
                    if (timeSignature.measurePosition < 0) return@forEach
                    val ticksPerFullNote = 4.0 * TICKS_PER_BEAT
                    if (prevTs != null) {
                        prevTicks +=
                            (
                                (timeSignature.measurePosition - prevTs!!.measurePosition) *
                                    (ticksPerFullNote * prevTs!!.numerator / prevTs!!.denominator)
                            ).roundToLong()
                    } else {
                        prevTicks =
                            (timeSignature.measurePosition * 4.0 * TICKS_PER_BEAT).roundToLong()
                    }
                    val body = BinaryWriter()
                    body.writeUInt8(0xD0)
                    body.writeUInt8(0x10)
                    body.writeUInt8(0x00)
                    body.writeUInt8(0x01)
                    body.writeUInt8(timeSignature.numerator)
                    body.writeUInt8(log2(timeSignature.denominator))
                    body.writeUInt8(0x08)
                    repeat(9) { body.writeUInt8(0) }
                    events.add(OutEvent(prevTicks, body.toByteArray()))
                    prevTs = timeSignature
                }
            }
            outTracks.add(OutTrack(track.name, events))
        }
        val out = BinaryWriter()
        out.writeAscii("SMF2CLIP")
        out.writeInt32((BASE_DCTPQ shl 16) + TICKS_PER_BEAT)
        for (track in outTracks) {
            val titleBytes = track.title.encodeToByteArray()
            if (titleBytes.isNotEmpty()) {
                val chunks = titleBytes.toList().chunked(12).map { it.toByteArray() }
                chunks.forEachIndexed { index, chunk ->
                    out.writeUInt8(0xD0)
                    out.writeUInt8(
                        when {
                            chunks.size == 1 -> 0x10
                            index == 0 -> 0x50
                            index == chunks.lastIndex -> 0xD0
                            else -> 0x90
                        },
                    )
                    out.writeUInt8(0x01)
                    out.writeUInt8(0x03)
                    out.writePaddedBytes(chunk, 12)
                }
            }
            out.writeUInt8(0xF0)
            out.writeUInt8(0x20)
            out.writeUInt8(0x00)
            out.writeUInt8(0x00)
            repeat(12) { out.writeUInt8(0) }
            // Stable sort by cumulative time, then convert to delta ticks.
            val sorted = track.events.sortedBy { it.time }
            var lastTime = 0L
            for (event in sorted) {
                val delta = event.time - lastTime
                lastTime = event.time
                out.writeInt32((delta + (BASE_DELTA_TICKS shl 16).toLong()).toInt())
                out.writeBytes(event.body)
            }
            out.writeUInt8(0xF0)
            out.writeUInt8(0x21)
            out.writeUInt8(0x00)
            out.writeUInt8(0x00)
            repeat(12) { out.writeUInt8(0) }
        }
        val blob =
            Blob(
                arrayOf(Uint8Array(out.bytes.toTypedArray())),
                BlobPropertyBag("application/octet-stream"),
            )
        val notifications =
            if (exportPitch) listOf(ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.Vxf.getFileName(project.name), notifications)
    }

    private fun generatePitchMetadata(
        track: Track,
        transformer: TickTimeTransformer,
    ): String? {
        val points = track.pitch?.getAbsoluteData(track.notes) ?: return null
        if (points.none { it.second != null }) return null
        val sequence = mutableListOf<VxPitchPoint>()
        var prev: VxPitchPoint? = null
        for ((tick, valueNullable) in points) {
            if (valueNullable == null) {
                prev = null
                continue
            }
            val pos = kotlin.math.truncate(transformer.tickToSec(tick) / PITCH_FRAME_SECOND).toInt()
            val vxPitch = (valueNullable - 69.0) * 100.0
            val last = prev
            if (last != null) {
                if (pos != last.position) {
                    for (interp in (last.position + 1)..pos) {
                        sequence.add(
                            VxPitchPoint(
                                position = interp,
                                pitch =
                                    last.pitch +
                                        (vxPitch - last.pitch) *
                                        ((interp - last.position).toDouble() / (pos - last.position)),
                            ),
                        )
                    }
                } else {
                    sequence.add(VxPitchPoint(position = pos, pitch = vxPitch))
                }
            } else {
                sequence.add(VxPitchPoint(position = pos, pitch = vxPitch))
            }
            prev = sequence.lastOrNull()
        }
        if (sequence.isEmpty()) return null
        val data =
            VxPitchData(
                VxTimeBasedPitchSequence(
                    timeFramePeriodSeconds = PITCH_FRAME_SECOND,
                    numFramesOverallSequence = sequence.last().position,
                    pitchSequence = sequence,
                ),
            )
        return json.encodeToString(VxPitchData.serializer(), data)
    }

    private fun log2(value: Int): Int {
        var v = value
        var result = 0
        while (v > 1) {
            v = v shr 1
            result++
        }
        return result
    }
}
