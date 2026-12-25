package core.process

import core.model.DEFAULT_BPM
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.process.pitch.bpmToSecPerTick
import core.process.pitch.toTickTimeTransformer
import kotlin.math.roundToLong

/**
 * Resets the time axis of this project to a constant [tempo], keeping the actual time position
 * of every note and pitch point, and resets the time signatures to the default one.
 * Ported from LibreSVIP's `reset_time_axis`.
 */
fun Project.resetTimeAxis(tempo: Double = DEFAULT_BPM): Project {
    val transformer = tempos.toTickTimeTransformer()
    val newSecPerTick = tempo.bpmToSecPerTick()

    fun Long.convertTick(): Long = (transformer.tickToSec(this) / newSecPerTick).roundToLong()
    return copy(
        tracks =
            tracks.map { track ->
                track.copy(
                    notes =
                        track.notes.map {
                            it.copy(tickOn = it.tickOn.convertTick(), tickOff = it.tickOff.convertTick())
                        },
                    pitch =
                        track.pitch?.copy(
                            data = track.pitch.data.map { (tick, value) -> tick.convertTick() to value },
                        ),
                )
            },
        tempos = listOf(Tempo(0, tempo)),
        timeSignatures = listOf(TimeSignature.default),
    )
}
