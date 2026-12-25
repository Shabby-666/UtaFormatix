package core.io

import core.model.ExportResult
import core.model.Format
import core.model.Note
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.process.pitch.getAbsoluteData
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Generates an SVG image of the notes and the pitch curve of a track, ported from LibreSVIP's
 * `svg` plugin. Only the first or the specified singing track is drawn.
 */
object Svg {
    private const val PADDING = 4
    private const val PIXEL_PER_BEAT = 48
    private const val NOTE_HEIGHT = 24
    private const val NOTE_ROUND = 4
    private const val NOTE_FILL_COLOR = "#ccffcc"
    private const val NOTE_STROKE_COLOR = "#006600"
    private const val NOTE_STROKE_WIDTH = 1
    private const val PITCH_STROKE_COLOR = "#99aa99"
    private const val PITCH_STROKE_WIDTH = 2
    private const val INNER_TEXT_COLOR = "#000000"
    private const val SIDE_TEXT_COLOR = "#000000"
    private const val GRID_COLOR = "#cccccc"
    private const val GRID_STROKE_WIDTH = 1

    private const val FONT_SIZE = NOTE_HEIGHT - 2 * PADDING

    suspend fun generate(
        project: Project,
        trackIndex: Int? = null,
        showGrid: Boolean = false,
    ): ExportResult {
        val track =
            trackIndex?.let { project.tracks.getOrNull(it) }
                ?: project.tracks.firstOrNull { it.notes.isNotEmpty() }
                ?: project.tracks.firstOrNull()
                ?: throw IllegalStateException("Project has no tracks")
        val pitchData = track.pitch?.getAbsoluteData(track.notes).orEmpty()
        val positionRangeStart =
            minOf(track.notes.firstOrNull()?.tickOn ?: 0, pitchData.firstOrNull()?.first ?: Long.MAX_VALUE)
                .takeUnless { it == Long.MAX_VALUE } ?: 0
        val positionRangeEnd =
            maxOf(track.notes.lastOrNull()?.tickOff ?: 0, pitchData.lastOrNull()?.first ?: Long.MIN_VALUE)
                .takeUnless { it == Long.MIN_VALUE } ?: 0
        var keyRangeStart = track.notes.minOfOrNull { it.key } ?: 60
        var keyRangeEnd = track.notes.maxOfOrNull { it.key } ?: 60
        for ((_, value) in pitchData) {
            if (value == null) continue
            keyRangeStart = minOf(keyRangeStart, floor(value).toInt())
            keyRangeEnd = maxOf(keyRangeEnd, ceil(value).toInt())
        }
        val width = (positionRangeEnd - positionRangeStart).toDouble() * PIXEL_PER_BEAT / TICKS_IN_BEAT
        val height = (keyRangeEnd - keyRangeStart + 1) * NOTE_HEIGHT
        val content =
            buildString {
                appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
                appendLine(
                    """<svg xmlns="http://www.w3.org/2000/svg" width="${width.format()}" height="$height">""",
                )
                appendLine(generateStyle())
                if (showGrid) {
                    generateGrid(project, positionRangeStart, positionRangeEnd, keyRangeStart, keyRangeEnd, height)
                        .forEach { appendLine(it) }
                }
                track.notes.forEach { note ->
                    appendNote(note, positionRangeStart, keyRangeEnd)
                }
                appendPitch(pitchData, positionRangeStart, keyRangeEnd)
                appendLine("</svg>")
            }
        val blob = Blob(arrayOf(content), BlobPropertyBag("image/svg+xml"))
        return ExportResult(blob, Format.Svg.getFileName(project.name), listOf())
    }

    private fun generateStyle(): String =
        """<style>
.note {
    fill: $NOTE_FILL_COLOR;
    stroke: $NOTE_STROKE_COLOR;
    stroke-width: ${NOTE_STROKE_WIDTH}px;
}
.pitch {
    fill: none;
    stroke: $PITCH_STROKE_COLOR;
    stroke-width: ${PITCH_STROKE_WIDTH}px;
}
text {
    font-size: ${FONT_SIZE}px;
    text-anchor: start;
}
.inner {
    fill: $INNER_TEXT_COLOR;
}
.side {
    fill: $SIDE_TEXT_COLOR;
    font-size: ${(FONT_SIZE - 4).coerceAtLeast(10)}px;
}
.line {
    fill: none;
    stroke: $GRID_COLOR;
    stroke-width: ${GRID_STROKE_WIDTH}px;
}
</style>"""

    private fun generateGrid(
        project: Project,
        positionRangeStart: Long,
        positionRangeEnd: Long,
        keyRangeStart: Int,
        keyRangeEnd: Int,
        height: Int,
    ): List<String> {
        val lines = mutableListOf<String>()

        fun addVerticalLine(tick: Long) {
            if (tick < positionRangeStart) return
            val x = ((tick - positionRangeStart) * PIXEL_PER_BEAT / TICKS_IN_BEAT).toInt()
            lines.add("""<line x1="$x" y1="0" x2="$x" y2="$height" class="line" />""")
        }
        var pos = 0L
        val timeSignatures = project.timeSignatures
        timeSignatures.zipWithNext().forEach { (previous, timeSignature) ->
            val beatLength = (timeSignature.measurePosition - previous.measurePosition) * previous.numerator
            for (beatOffset in 0 until beatLength) {
                addVerticalLine(pos + beatOffset * TICKS_IN_BEAT)
            }
            pos += beatLength.toLong() * TICKS_IN_BEAT
        }
        var current = pos
        while (current <= positionRangeEnd) {
            current += TICKS_IN_BEAT
            addVerticalLine(current)
        }
        for (key in keyRangeStart..keyRangeEnd) {
            val y = (keyRangeEnd - key) * NOTE_HEIGHT
            lines.add(
                """<line x1="0" y1="$y" x2="${((positionRangeEnd - positionRangeStart) * PIXEL_PER_BEAT / TICKS_IN_BEAT).toInt()}" y2="$y" class="line" />""",
            )
        }
        return lines
    }

    private fun StringBuilder.appendNote(
        note: Note,
        positionRangeStart: Long,
        keyRangeEnd: Int,
    ) {
        val x = ((note.tickOn - positionRangeStart) * PIXEL_PER_BEAT / TICKS_IN_BEAT).toInt()
        val y = (keyRangeEnd - note.key) * NOTE_HEIGHT
        val width = ((note.tickOff - positionRangeStart) * PIXEL_PER_BEAT / TICKS_IN_BEAT).toInt() - x
        appendLine(
            """<rect x="$x" y="$y" width="$width" height="$NOTE_HEIGHT" rx="$NOTE_ROUND" ry="$NOTE_ROUND" class="note" />""",
        )
        val textX = ((note.tickOn - positionRangeStart) * PIXEL_PER_BEAT / TICKS_IN_BEAT + PADDING).toInt()
        val lowerTextY = ((keyRangeEnd - note.key + 2) * NOTE_HEIGHT - PADDING)
        appendText(note.lyric, textX, lowerTextY, "side")
        note.phoneme?.takeIf { it.isNotEmpty() }?.let {
            val innerTextY = (keyRangeEnd - note.key + 1) * NOTE_HEIGHT - PADDING * 1.5
            appendText(it, textX, innerTextY.toInt(), "inner")
        }
    }

    private fun StringBuilder.appendText(
        text: String,
        x: Int,
        y: Int,
        className: String,
    ) {
        appendLine(
            """<text x="$x" y="$y" class="$className">${text.escapeXml()}</text>""",
        )
    }

    private fun StringBuilder.appendPitch(
        pitchData: List<Pair<Long, Double?>>,
        positionRangeStart: Long,
        keyRangeEnd: Int,
    ) {
        var buffer = mutableListOf<Pair<Long, Double>>()

        fun flush() {
            if (buffer.size > 1) {
                val points =
                    buffer.joinToString(" ") { (tick, value) ->
                        val x = (tick - positionRangeStart).toDouble() * PIXEL_PER_BEAT / TICKS_IN_BEAT
                        val y = (keyRangeEnd - value + 0.5) * NOTE_HEIGHT
                        "${x.format()},${y.format()}"
                    }
                appendLine("""<polyline points="$points" class="pitch" />""")
            }
            buffer = mutableListOf()
        }
        for ((tick, value) in pitchData) {
            if (value == null) {
                flush()
            } else {
                buffer.add(tick to value)
            }
        }
        flush()
    }

    private fun Double.format(): String {
        val rounded = (this * 1e6).roundToLong() / 1e6
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    }

    private fun String.escapeXml(): String =
        replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
