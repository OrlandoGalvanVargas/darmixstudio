package com.darmix.darmixstudio.audio

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

enum class TunerMode { Auto, Fixed, Chromatic }

data class GuitarTuning(
    val id: String,
    val name: String,
    val group: String,
    val strings: List<Int>
) {
    val letters: String get() = strings.joinToString(" ") { Tuning.letter(it) }
}

data class TunerState(
    val active: Boolean = false,
    val listening: Boolean = false,
    val settling: Boolean = false,
    val frequency: Float = 0f,
    val note: String = "",
    val letter: String = "",
    val octave: Int = 0,
    val cents: Float = 0f,
    val reference: Float = Tuning.DEFAULT_REFERENCE,
    val tuning: GuitarTuning = Tuning.STANDARD,
    val mode: TunerMode = TunerMode.Auto,
    val selectedString: Int = 0,
    val activeString: Int? = null,
    val targetFrequency: Float = 0f,
    val tunedStrings: Set<Int> = emptySet(),
    val tonePlaying: Boolean = false,
    val locked: Boolean = false
) {
    val ready: Boolean get() = listening && !settling
    val inTune: Boolean get() = ready && locked
    val hasTarget: Boolean get() = mode != TunerMode.Chromatic && activeString != null
}

object Tuning {
    const val DEFAULT_REFERENCE = 440f
    const val IN_TUNE_CENTS = 3f
    const val IN_TUNE_RELEASE_CENTS = 5f
    const val CUSTOM_ID = "personalizada"

    private val solfege = listOf("Do", "Do♯", "Re", "Re♯", "Mi", "Fa", "Fa♯", "Sol", "Sol♯", "La", "La♯", "Si")
    private val letters = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val standard = listOf(40, 45, 50, 55, 59, 64)

    val STANDARD = GuitarTuning("estandar", "Estándar", "Estándar y afinaciones bajas", standard)

    val presets: List<GuitarTuning> = listOf(
        STANDARD,
        GuitarTuning("medio-abajo", "Medio tono abajo (E♭)", "Estándar y afinaciones bajas", standard.map { it - 1 }),
        GuitarTuning("tono-abajo", "Un tono abajo (D)", "Estándar y afinaciones bajas", standard.map { it - 2 }),
        GuitarTuning("cs-estandar", "C♯ estándar", "Estándar y afinaciones bajas", standard.map { it - 3 }),
        GuitarTuning("c-estandar", "C estándar", "Estándar y afinaciones bajas", standard.map { it - 4 }),
        GuitarTuning("b-estandar", "B estándar", "Estándar y afinaciones bajas", standard.map { it - 5 }),
        GuitarTuning("medio-arriba", "Medio tono arriba (F)", "Estándar y afinaciones bajas", standard.map { it + 1 }),
        GuitarTuning("drop-d", "Drop D", "Drop", listOf(38, 45, 50, 55, 59, 64)),
        GuitarTuning("drop-cs", "Drop C♯", "Drop", listOf(37, 44, 49, 54, 58, 63)),
        GuitarTuning("drop-c", "Drop C", "Drop", listOf(36, 43, 48, 53, 57, 62)),
        GuitarTuning("drop-b", "Drop B", "Drop", listOf(35, 42, 47, 52, 56, 61)),
        GuitarTuning("drop-a", "Drop A", "Drop", listOf(33, 40, 45, 50, 54, 59)),
        GuitarTuning("doble-drop-d", "Doble Drop D", "Drop", listOf(38, 45, 50, 55, 59, 62)),
        GuitarTuning("dadgad", "DADGAD", "Abiertas y modales", listOf(38, 45, 50, 55, 57, 62)),
        GuitarTuning("open-d", "Open D", "Abiertas y modales", listOf(38, 45, 50, 54, 57, 62)),
        GuitarTuning("open-dm", "Open D menor", "Abiertas y modales", listOf(38, 45, 50, 53, 57, 62)),
        GuitarTuning("open-g", "Open G", "Abiertas y modales", listOf(38, 43, 50, 55, 59, 62)),
        GuitarTuning("open-gm", "Open G menor", "Abiertas y modales", listOf(38, 43, 50, 55, 58, 62)),
        GuitarTuning("open-e", "Open E", "Abiertas y modales", listOf(40, 47, 52, 56, 59, 64)),
        GuitarTuning("open-a", "Open A", "Abiertas y modales", listOf(40, 45, 52, 57, 61, 64)),
        GuitarTuning("open-c", "Open C", "Abiertas y modales", listOf(36, 43, 48, 55, 60, 64)),
        GuitarTuning("open-c6", "Open C6", "Abiertas y modales", listOf(36, 45, 48, 55, 60, 64))
    )

    fun find(id: String, custom: List<Int>?): GuitarTuning = when {
        id == CUSTOM_ID && custom != null && custom.size == 6 -> custom(custom)
        else -> presets.firstOrNull { it.id == id } ?: STANDARD
    }

    fun custom(strings: List<Int>): GuitarTuning = GuitarTuning(CUSTOM_ID, "Personalizada", "Personalizada", strings)

    fun letter(midi: Int): String = letters[((midi % 12) + 12) % 12]

    fun solfege(midi: Int): String = solfege[((midi % 12) + 12) % 12]

    fun octave(midi: Int): Int = Math.floorDiv(midi, 12) - 1

    fun label(midi: Int): String = "${letter(midi)}${octave(midi)}"

    fun frequency(midi: Int, reference: Float): Float = (reference * 2.0.pow((midi - 69) / 12.0)).toFloat()

    fun cents(frequency: Float, target: Float): Float = (1200.0 * log2(frequency.toDouble() / target)).toFloat()

    fun stringName(index: Int): String = "${6 - index}ª"

    fun nearestString(frequency: Float, tuning: GuitarTuning, reference: Float): Pair<Int, Float> {
        var best = 0
        var bestCents = Float.MAX_VALUE
        tuning.strings.forEachIndexed { index, midi ->
            val c = cents(frequency, frequency(midi, reference))
            if (abs(c) < abs(bestCents)) {
                best = index
                bestCents = c
            }
        }
        return best to bestCents
    }

    fun nearestMidi(frequency: Float, reference: Float): Int =
        (69.0 + 12.0 * log2(frequency.toDouble() / reference)).roundToInt()
}
