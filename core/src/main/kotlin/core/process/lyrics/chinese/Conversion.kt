package core.process.lyrics.chinese

import core.external.Resources
import core.model.Project

fun convertChineseLyricsToPinyin(project: Project): Project {
    val tracks =
        project.tracks.map { track ->
            track.copy(
                notes =
                    track.notes.map { note ->
                        note.copy(lyric = note.lyric.toPinyin())
                    },
            )
        }
    return project.copy(tracks = tracks)
}

private fun String.toPinyin(): String = dictionary[this] ?: this

/**
 * Converts a Chinese lyric to space-separated pinyin syllables, keeping other characters as-is.
 */
fun String.toPinyinSyllables(): String =
    map { char -> dictionary[char.toString()] ?: char.toString() }
        .filterNot { it == " " }
        .joinToString(" ")

private val dictionary by lazy {
    Resources.chineseLyricsDictionaryText
        .lines()
        .map { it.split(",") }
        .associate { it[0] to it[1] }
}
