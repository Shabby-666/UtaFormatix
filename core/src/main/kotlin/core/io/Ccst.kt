package core.io

import core.exception.IllegalFileException
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.util.getElementListByTagName
import core.util.getSingleElementByTagNameOrNull
import core.util.nameWithoutExtension
import core.util.readText
import org.w3c.dom.Element
import org.w3c.dom.XMLDocument
import org.w3c.dom.parsing.DOMParser
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File

/**
 * CeVIO AI track file (.ccst), ported from LibreSVIP's `ccst` plugin.
 */
object Ccst {
    private const val TICK_RATE = 2.0

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val document = DOMParser().parseFromString(file.readText(), "text/xml") as XMLDocument
        val root = document.documentElement ?: throw IllegalFileException.XmlRootNotFound()
        val groupNodes = root.getSingleElementByTagNameOrNull("Groups")?.getElementListByTagName("Group").orEmpty()
        val unitNodes =
            root
                .getSingleElementByTagNameOrNull("Units")
                ?.getElementListByTagName("Unit")
                .orEmpty()
                .filter { it.getAttribute("Category") == "SingerSong" }
        val tracks = mutableListOf<Track>()
        val tempos = mutableListOf<Tempo>()
        val timeSignatures = mutableListOf<TimeSignature>()
        unitNodes.forEach { unitNode ->
            val groupId = unitNode.getAttribute("Group")
            val group = groupNodes.firstOrNull { it.getAttribute("Id") == groupId }
            val trackName = group?.getAttribute("Name") ?: ""
            val song = unitNode.getSingleElementByTagNameOrNull("Song") ?: return@forEach
            song
                .getSingleElementByTagNameOrNull("Tempo")
                ?.getElementListByTagName("Sound")
                .orEmpty()
                .forEach { sound ->
                    val clock = sound.getAttribute("Clock")?.toIntOrNull() ?: return@forEach
                    val bpm = sound.getAttribute("Tempo")?.toDoubleOrNull() ?: return@forEach
                    tempos.add(Tempo((clock / TICK_RATE).toLong(), bpm))
                }
            timeSignatures.addAll(parseTimeSignatures(song))
            val notes =
                song
                    .getSingleElementByTagNameOrNull("Score")
                    ?.getElementListByTagName("Note")
                    .orEmpty()
                    .mapIndexedNotNull { index, noteNode ->
                        val clock = noteNode.getAttribute("Clock")?.toIntOrNull() ?: return@mapIndexedNotNull null
                        val duration = noteNode.getAttribute("Duration")?.toIntOrNull() ?: return@mapIndexedNotNull null
                        val pitchStep =
                            noteNode.getAttribute("PitchStep")?.toIntOrNull() ?: return@mapIndexedNotNull null
                        val pitchOctave =
                            noteNode.getAttribute("PitchOctave")?.toIntOrNull() ?: return@mapIndexedNotNull null
                        val rawLyric = noteNode.getAttribute("Lyric") ?: ""
                        if (rawLyric.isEmpty()) return@mapIndexedNotNull null
                        val lyric = rawLyric.takeUnless { it == "\u30FC" } ?: "-"
                        val phonemeText = noteNode.getAttribute("Phonetic") ?: ""
                        val phoneme = phonemeText.replace(",", " ").takeIf { it.isNotEmpty() }
                        Note(
                            id = index,
                            key = pitchStep + (pitchOctave + 1) * 12,
                            lyric = lyric,
                            phoneme = phoneme,
                            tickOn = (clock / TICK_RATE).toLong(),
                            tickOff = ((clock + duration) / TICK_RATE).toLong(),
                        )
                    }
            tracks.add(
                Track(
                    id = tracks.size,
                    name = trackName.ifEmpty { "Track ${tracks.size + 1}" },
                    notes = notes,
                ),
            )
        }
        return Project(
            format = Format.Ccst,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures.distinctBy { it.measurePosition }.ifEmpty { listOf(TimeSignature.default) },
            tempos = tempos.distinctBy { it.tickPosition }.ifEmpty { listOf(Tempo.default) },
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parseTimeSignatures(song: Element): List<TimeSignature> {
        val timeNodes =
            song
                .getSingleElementByTagNameOrNull("Beat")
                ?.getElementListByTagName("Time")
                .orEmpty()
        val result = mutableListOf<TimeSignature>(TimeSignature(0, 4, 4))
        var previousTick = 0L
        for (timeNode in timeNodes) {
            val clock = timeNode.getAttribute("Clock")?.toIntOrNull() ?: continue
            val numerator = timeNode.getAttribute("Beats")?.toIntOrNull() ?: continue
            val denominator = timeNode.getAttribute("BeatType")?.toIntOrNull() ?: continue
            val tick = (clock / TICK_RATE).toLong()
            val ticksInMeasure = result.last().ticksInMeasure
            val measureDiff = (tick - previousTick) / ticksInMeasure
            result.add(TimeSignature(result.last().measurePosition + measureDiff.toInt(), numerator, denominator))
            previousTick = tick
        }
        return result
    }

    suspend fun generate(project: Project): ExportResult {
        val content =
            buildString {
                appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
                appendLine("""<Definition Id="">""")
                appendLine("  <Units>")
                project.tracks.forEachIndexed { index, track ->
                    val groupId = "group-${index + 1}"
                    appendLine(
                        """    <Unit CastId="" Category="SingerSong" Group="$groupId" Language="Japanese">""",
                    )
                    appendLine("      <Song>")
                    appendLine("        <Tempo>")
                    project.tempos.forEach {
                        appendLine(
                            """          <Sound Clock="${(it.tickPosition * TICK_RATE).toInt()}" Tempo="${it.bpm}" />""",
                        )
                    }
                    appendLine("        </Tempo>")
                    appendLine("        <Beat>")
                    generateTimeSignatures(project.timeSignatures).forEach { (clock, numerator, denominator) ->
                        appendLine("""          <Time Clock="$clock" Beats="$numerator" BeatType="$denominator" />""")
                    }
                    appendLine("        </Beat>")
                    appendLine("        <Score>")
                    track.notes.forEach {
                        appendLine(
                            """          <Note Clock="${(it.tickOn * TICK_RATE).toInt()}" Duration="${
                                ((it.tickOff - it.tickOn) * TICK_RATE).toInt()
                            }" Language="Japanese" Lyric="${it.lyric.escapeXml()}" PitchOctave="${it.key / 12 - 1}" PitchStep="${
                                it.key % 12
                            }" Phonetic="${(it.phoneme ?: "").replace(
                                " ",
                                ",",
                            ).escapeXml()}" Syllabic="3" DoReMi="true" />""",
                        )
                    }
                    appendLine("        </Score>")
                    appendLine("        <Parameter />")
                    appendLine("      </Song>")
                    appendLine("    </Unit>")
                }
                appendLine("  </Units>")
                appendLine("  <Groups>")
                project.tracks.forEachIndexed { index, track ->
                    appendLine(
                        """    <Group Id="group-${index + 1}" Name="${track.name.escapeXml()}" Category="SingerSong" />""",
                    )
                }
                appendLine("  </Groups>")
                appendLine("""  <SoundSetting Rhythm="4/4" MasterVolume="0" />""")
                appendLine("</Definition>")
            }
        val blob = Blob(arrayOf(content), BlobPropertyBag("text/xml"))
        return ExportResult(blob, Format.Ccst.getFileName(project.name), listOf())
    }

    private fun generateTimeSignatures(timeSignatures: List<TimeSignature>): List<Triple<Int, Int, Int>> {
        val result = mutableListOf<Triple<Int, Int, Int>>()
        var currentBeat = 0
        var currentMeasure = 0
        var beatLength = 4.0
        for (timeSignature in timeSignatures) {
            currentBeat += ((timeSignature.measurePosition - currentMeasure) * beatLength).toInt()
            beatLength = timeSignature.numerator.toDouble() / timeSignature.denominator * 4
            currentMeasure = timeSignature.measurePosition
            result.add(
                Triple(
                    (currentBeat * TICKS_IN_BEAT * TICK_RATE).toInt(),
                    timeSignature.numerator,
                    timeSignature.denominator,
                ),
            )
        }
        return result
    }

    private fun String.escapeXml(): String =
        replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
