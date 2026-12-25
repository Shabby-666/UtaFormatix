package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.ExportNotification
import core.model.ExportResult
import core.model.FeatureConfig
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.contains
import core.process.pitch.VocaloidPartPitchData
import core.process.pitch.generateForVocaloid
import core.process.pitch.pitchFromVocaloidParts
import core.util.nameWithoutExtension
import core.util.readText
import org.w3c.dom.Element
import org.w3c.dom.parsing.DOMParser
import org.w3c.dom.parsing.XMLSerializer
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.round

/**
 * Cadencii project file (.xvsq), ported from LibreSVIP's `xvsq` plugin.
 * The file is an XML serialization of VsqFileEx.
 */
object Xvsq {
    private fun Element.children(): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index) ?: continue
            if (node is Element) result.add(node)
        }
        return result
    }

    private fun Element.children(tag: String): List<Element> =
        children().filter { it.tagName.equals(tag, ignoreCase = true) }

    private fun Element.child(tag: String): Element? = children(tag).firstOrNull()

    private fun Element.childText(tag: String): String? = child(tag)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    private fun Element.appendChildElement(
        document: org.w3c.dom.Document,
        tag: String,
        value: Any? = null,
    ): Element {
        val element = document.createElement(tag)
        element.textContent = value?.toString() ?: ""
        appendChild(element)
        return element
    }

    private fun bpmToTempo(bpm: Double): Int = round(60_000_000.0 / bpm.coerceAtLeast(1.0)).toInt()

    private fun tempoToBpm(tempo: Int): Double = if (tempo > 0) 60_000_000.0 / tempo else DEFAULT_BPM

    private fun barLength(signature: TimeSignature): Long =
        (TICKS_IN_BEAT * 4L * signature.numerator / signature.denominator.coerceAtLeast(1))

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val document =
            runCatching { DOMParser().parseFromString(file.readText(), "text/xml") as org.w3c.dom.XMLDocument }
                .getOrElse { throw IllegalFileException.IllegalXvsqFile() }
        val root = document.documentElement ?: throw IllegalFileException.IllegalXvsqFile()
        if (!root.tagName.equals("VsqFileEx", ignoreCase = true)) {
            throw IllegalFileException.IllegalXvsqFile()
        }
        val preMeasure = root.child("Master")?.childText("PreMeasure")?.toIntOrNull() ?: 1
        val rawTimeSignatures =
            root
                .child("TimesigTable")
                ?.children("TimeSigTableEntry")
                .orEmpty()
                .mapNotNull { entry ->
                    val barCount = entry.childText("BarCount")?.toIntOrNull() ?: 0
                    val numerator = entry.childText("Numerator")?.toIntOrNull() ?: 4
                    val denominator = entry.childText("Denominator")?.toIntOrNull() ?: 4
                    Triple(barCount, numerator, denominator)
                }
        if (rawTimeSignatures.isEmpty()) throw IllegalFileException.IllegalXvsqFile()
        val signatures = mutableListOf<TimeSignature>()
        var barIndex = -preMeasure
        for ((barCount, numerator, denominator) in rawTimeSignatures) {
            barIndex += barCount
            signatures.add(TimeSignature(barIndex, numerator, denominator))
        }
        var tickPrefix = 0L
        var measure = 0
        for (signature in signatures) {
            tickPrefix += (signature.measurePosition - measure) * barLength(signature)
            measure = signature.measurePosition
        }
        tickPrefix += (preMeasure - measure) * barLength(signatures.last())
        val timeSignatures =
            signatures
                .filter { it.measurePosition >= preMeasure }
                .map { it.copy(measurePosition = it.measurePosition - preMeasure) }
                .ifEmpty { listOf(TimeSignature.default) }
        val rawTempos =
            root
                .child("TempoTable")
                ?.children("TempoTableEntry")
                .orEmpty()
                .mapNotNull { entry ->
                    val clock = entry.childText("Clock")?.toLongOrNull() ?: return@mapNotNull null
                    val tempo = entry.childText("Tempo")?.toIntOrNull() ?: return@mapNotNull null
                    Tempo(clock, tempoToBpm(tempo))
                }
        val tempos = skipTempos(rawTempos, tickPrefix)
        val vsqTracks =
            root
                .child("Track")
                ?.children("VsqTrack")
                .orEmpty()
                .drop(1)
        val tracks =
            vsqTracks.mapIndexedNotNull { index, trackNode ->
                val metaText = trackNode.child("MetaText") ?: return@mapIndexedNotNull null
                val events = metaText.child("Events")?.child("Events")
                val vsqEvents = events?.children("VsqEvent")
                if (vsqEvents == null) return@mapIndexedNotNull null
                val name = metaText.child("Common")?.childText("Name") ?: "Track ${index + 1}"
                val notes = mutableListOf<Note>()
                for (event in vsqEvents) {
                    val id = event.child("ID") ?: continue
                    when (id.childText("type")?.lowercase()) {
                        "singer" -> Unit
                        "anote" -> {
                            val clock = event.childText("Clock")?.toLongOrNull() ?: continue
                            if (clock < tickPrefix) continue
                            val length = id.childText("Length")?.toLongOrNull() ?: 0L
                            val key = id.childText("Note")?.toIntOrNull() ?: 60
                            val lyricHandle = id.child("LyricHandle")?.child("L0")
                            val lyric = lyricHandle?.childText("Phrase") ?: ""
                            val pronunciation =
                                lyricHandle
                                    ?.takeIf { it.childText("PhoneticSymbolProtected") == "true" }
                                    ?.childText("PhoneticSymbol")
                            notes.add(
                                Note(
                                    id = notes.size,
                                    key = key,
                                    lyric = lyric,
                                    tickOn = clock - tickPrefix,
                                    tickOff = clock - tickPrefix + length,
                                    phoneme = pronunciation,
                                ),
                            )
                        }
                    }
                }
                val pitch = parsePitch(metaText, tickPrefix, notes)
                Track(
                    id = index,
                    name = name.ifEmpty { "Track ${index + 1}" },
                    notes = notes,
                    pitch = pitch,
                )
            }
        return Project(
            format = Format.Xvsq,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parsePitch(
        metaText: Element,
        tickPrefix: Long,
        notes: List<Note>,
    ): Pitch? {
        val pit = parseBpList(metaText.child("PIT"))
        val pbs = parseBpList(metaText.child("PBS"))
        if (pit.isEmpty()) return null
        val data =
            VocaloidPartPitchData(
                startPos = 0,
                pit = pit.map { VocaloidPartPitchData.Event(it.first - tickPrefix, it.second) },
                pbs = pbs.map { VocaloidPartPitchData.Event(it.first - tickPrefix, it.second) },
            )
        return pitchFromVocaloidParts(listOf(data)).takeIf { notes.isNotEmpty() }
    }

    private fun parseBpList(element: Element?): List<Pair<Long, Int>> {
        val data = element?.childText("Data") ?: return listOf()
        return data.split(",").mapNotNull { item ->
            val (x, y) =
                item.split("=", limit = 2).let {
                    if (it.size == 2) it[0] to it[1] else return@mapNotNull null
                }
            val pos = x.toDoubleOrNull()?.toLong() ?: return@mapNotNull null
            val value = y.toIntOrNull() ?: return@mapNotNull null
            pos to value
        }
    }

    private fun skipTempos(
        source: List<Tempo>,
        tickPrefix: Long,
    ): List<Tempo> {
        val result =
            source
                .filter { it.tickPosition >= tickPrefix }
                .map { it.copy(tickPosition = it.tickPosition - tickPrefix) }
                .toMutableList()
        if (result.isEmpty() || result.first().tickPosition > 0) {
            val previous =
                source.lastOrNull { it.tickPosition <= tickPrefix }
                    ?: Tempo.default
            result.add(0, previous.copy(tickPosition = 0))
        }
        return result.sortedBy { it.tickPosition }.distinctBy { it.tickPosition }
    }

    private fun shiftTempos(
        source: List<Tempo>,
        tickPrefix: Long,
    ): List<Tempo> =
        if (source.isEmpty()) {
            listOf(Tempo.default)
        } else {
            listOf(source.first().copy(tickPosition = 0)) +
                source.drop(1).map { it.copy(tickPosition = it.tickPosition + tickPrefix) }
        }

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig> = listOf(),
    ): ExportResult {
        val document = DOMParser().parseFromString("<VsqFileEx/>", "text/xml") as org.w3c.dom.XMLDocument
        val root = document.documentElement!!
        val preMeasure = maxOf(project.measurePrefix, 1)
        val firstBarLength = barLength(project.timeSignatures.firstOrNull() ?: TimeSignature.default)
        val tickPrefix = firstBarLength * preMeasure

        root.appendChildElement(document, "Track").apply {
            appendChildElement(document, "VsqTrack")
            project.tracks.forEach { track ->
                val trackNode = appendChildElement(document, "VsqTrack")
                val metaText = trackNode.appendChildElement(document, "MetaText")
                metaText.appendChildElement(document, "Common").apply {
                    appendChildElement(document, "Version", "4")
                    appendChildElement(document, "Name", track.name)
                    appendChildElement(document, "Color", "179,181,123")
                    appendChildElement(document, "DynamicsMode", 1)
                    appendChildElement(document, "PlayMode", 1)
                    appendChildElement(document, "LastPlayMode", 1)
                }
                val events =
                    metaText
                        .appendChildElement(document, "Events")
                        .appendChildElement(document, "Events")
                events.appendChildElement(document, "VsqEvent").apply {
                    appendChildElement(document, "InternalID", 0)
                    appendChildElement(document, "Clock", 0)
                    appendChildElement(document, "ID").apply {
                        appendChildElement(document, "type", "Singer")
                        appendChildElement(document, "IconHandle").appendChildElement(document, "Ids", "")
                        appendChildElement(document, "Note", 0)
                        appendStandardIdFields(this, document, 0)
                    }
                }
                track.notes.forEachIndexed { index, note ->
                    events.appendChildElement(document, "VsqEvent").apply {
                        appendChildElement(document, "InternalID", index + 1)
                        appendChildElement(document, "Clock", note.tickOn + tickPrefix)
                        appendChildElement(document, "ID").apply {
                            appendChildElement(document, "type", "Anote")
                            appendChildElement(document, "Note", note.key)
                            appendChildElement(document, "LyricHandle").appendChildElement(document, "L0").apply {
                                appendChildElement(document, "Phrase", note.lyric)
                                appendChildElement(document, "UnknownFloat", 1)
                                appendChildElement(document, "PhoneticSymbolProtected", note.phoneme != null)
                                appendChildElement(document, "ConsonantAdjustment", 0)
                                appendChildElement(document, "PhoneticSymbol", note.phoneme ?: "")
                            }
                            appendStandardIdFields(this, document, note.length)
                        }
                    }
                }
                val exportPitch = features.contains(core.model.Feature.ConvertPitch)
                val rawPitch =
                    if (exportPitch) {
                        track.pitch?.generateForVocaloid(track.notes)
                    } else {
                        null
                    }
                appendBpList(
                    document,
                    metaText,
                    "PIT",
                    default = 0,
                    minimum = -8192,
                    maximum = 8191,
                    points = rawPitch?.pit.orEmpty().map { (it.pos + tickPrefix) to it.value },
                )
                appendBpList(
                    document,
                    metaText,
                    "PBS",
                    default = 2,
                    minimum = 0,
                    maximum = 24,
                    points = rawPitch?.pbs.orEmpty().map { (it.pos + tickPrefix) to it.value },
                )
            }
        }

        root.appendChildElement(document, "TempoTable").apply {
            shiftTempos(project.tempos, tickPrefix).forEach { tempo ->
                appendChildElement(document, "TempoTableEntry").apply {
                    appendChildElement(document, "Clock", tempo.tickPosition)
                    appendChildElement(document, "Tempo", bpmToTempo(tempo.bpm))
                    appendChildElement(document, "Time", tempo.tickPosition * 2.0 / firstBarLength)
                }
            }
        }
        root.appendChildElement(document, "TimesigTable").apply {
            val signatures = project.timeSignatures.ifEmpty { listOf(TimeSignature.default) }
            var ticks = 0.0
            var prev: TimeSignature? = null
            signatures.forEach { signature ->
                val barIndex = prev?.measurePosition ?: 0
                if (prev != null) ticks += barLength(prev) * (signature.measurePosition - barIndex)
                appendChildElement(document, "TimeSigTableEntry").apply {
                    appendChildElement(document, "Clock", ticks.toLong())
                    appendChildElement(document, "Numerator", signature.numerator)
                    appendChildElement(document, "Denominator", signature.denominator)
                    appendChildElement(
                        document,
                        "BarCount",
                        signature.measurePosition - barIndex + if (prev == null) preMeasure else 0,
                    )
                }
                prev = signature
            }
        }
        val totalClocks =
            project.tracks.maxOfOrNull { track -> track.notes.maxOfOrNull { it.tickOff } ?: 0L }
                ?: 0L
        root.appendChildElement(document, "TotalClocks", totalClocks + tickPrefix)
        root.appendChildElement(document, "Master").appendChildElement(document, "PreMeasure", preMeasure)
        root.appendChildElement(document, "Mixer").appendChildElement(document, "Slave").apply {
            project.tracks.forEach {
                appendChildElement(document, "VsqMixerEntry").apply {
                    appendChildElement(document, "Solo", 0)
                    appendChildElement(document, "Mute", 0)
                }
            }
        }
        root.appendChildElement(document, "AttachedCurves")
        root.appendChildElement(document, "BgmFiles")
        root.appendChildElement(document, "cacheDir", "")
        root.appendChildElement(document, "config")

        val content = XMLSerializer().serializeToString(document)
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/xml"))
        val notifications =
            if (features.contains(core.model.Feature.ConvertPitch)) {
                listOf(ExportNotification.PitchDataExported)
            } else {
                listOf()
            }
        return ExportResult(blob, Format.Xvsq.getFileName(project.name), notifications)
    }

    private fun appendStandardIdFields(
        parent: Element,
        document: org.w3c.dom.Document,
        length: Long,
    ) {
        parent.apply {
            appendChildElement(document, "Dynamics", 64)
            appendChildElement(document, "PMBendDepth", 8)
            appendChildElement(document, "PMBendLength", 0)
            appendChildElement(document, "PMbPortamentoUse", 3)
            appendChildElement(document, "DEMdecGainRate", 50)
            appendChildElement(document, "DEMaccent", 50)
            appendChildElement(document, "VibratoDelay", 0)
            appendChildElement(document, "pMeanOnsetFirstNote", 10)
            appendChildElement(document, "vMeanNoteTransition", 12)
            appendChildElement(document, "d4mean", 24)
            appendChildElement(document, "pMeanEndingNote", 12)
            appendChildElement(document, "Length", length)
        }
    }

    private fun appendBpList(
        document: org.w3c.dom.Document,
        parent: Element,
        name: String,
        default: Int,
        minimum: Int,
        maximum: Int,
        points: List<Pair<Long, Int>>,
    ) {
        val element = parent.appendChildElement(document, name)
        element.appendChildElement(document, "Default", default)
        element.appendChildElement(document, "Name", name.lowercase())
        element.appendChildElement(document, "Maximum", maximum)
        element.appendChildElement(document, "Minimum", minimum)
        element.appendChildElement(document, "Data", points.joinToString(",") { (x, y) -> "$x=$y" })
    }
}
