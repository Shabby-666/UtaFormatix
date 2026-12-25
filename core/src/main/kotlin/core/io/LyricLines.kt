package core.io

import core.model.Note

/**
 * Shared logic for the lyric-line based formats (ASS / LRC / SRT), ported from LibreSVIP.
 */
enum class LyricSplitOption {
    Both,
    Gap,
    Symbol,
}

/**
 * The characters treated as punctuation / symbols and stripped from the lyrics.
 * Ported from LibreSVIP's `SYMBOL_PATTERN`, which combines ASCII punctuation
 * (except "-") with `zhon.hanzi.punctuation`.
 */
internal const val SYMBOL_CHARS =
    "!\"#\$%&'()*+,./:;<=>?[\\]^_`{|}~" +
        "＂＃＄％＆＇（）＊＋，－／：；＜＝＞＠［＼］＾＿｀｛｜｝～｟｠｡｢｣､、〃《》「」『』【】〔〕〖〗〘〙〚〛〜〝〞〟〰〾〿–—‘’‛“”„‟…‧﹏"

internal val LATIN_ALPHABET = Regex("[a-zA-Z]+")

internal fun String.containsSymbol() = any { it in SYMBOL_CHARS }

internal fun String.removeSymbols() = filterNot { it in SYMBOL_CHARS }

/**
 * Splits [notes] into lines, following LibreSVIP's `SplitOption` behavior.
 */
internal fun List<Note>.splitIntoLyricLines(splitBy: LyricSplitOption = LyricSplitOption.Both): List<List<Note>> {
    if (isEmpty()) return emptyList()
    val lines = mutableListOf<List<Note>>()
    var buffer = mutableListOf<Note>()
    forEachIndexed { index, note ->
        buffer.add(note)
        val conditionSymbol = note.lyric.containsSymbol()
        val conditionGap = index + 1 < size && this[index + 1].tickOn - note.tickOff >= GAP_THRESHOLD_TICKS
        val splitCondition =
            when (splitBy) {
                LyricSplitOption.Symbol -> conditionSymbol
                LyricSplitOption.Gap -> conditionGap
                LyricSplitOption.Both -> conditionSymbol || conditionGap
            }
        val commit = splitCondition || index + 1 == size
        if (commit) {
            lines.add(buffer)
            buffer = mutableListOf()
        }
    }
    return lines
}

/**
 * 60 ticks at the 480 ticks-per-beat resolution used by both projects: a thirty-second note.
 */
private const val GAP_THRESHOLD_TICKS = 60L

/**
 * Joins the lyrics of [notes] into a single line of text.
 */
internal fun List<Note>.joinLyrics(ignoreSlurNotes: Boolean = true): String =
    joinToString("") { note ->
        if (ignoreSlurNotes && note.lyric == "-") {
            ""
        } else {
            note.lyric.removeSymbols() + if (LATIN_ALPHABET.containsMatchIn(note.lyric)) " " else ""
        }
    }
