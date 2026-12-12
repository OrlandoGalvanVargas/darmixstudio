package com.darmix.darmixstudio.data

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlin.random.Random

@Serializable
data class DrumPart(
    val style: String,
    val bpm: Float,
    val startBar: Int = 0,
    val bars: Int = 32,
    val fillEvery: Int = 4,
    val crashStart: Boolean = true,
    val ending: Boolean = true,
    val sticks: Boolean = false,
    val sticksInTake: Boolean = false,
    val kit: Int = -1,
    val seed: Int = 1
)

data class DrumKit(val program: Int, val name: String)

enum class DrumFill { NONE, SNARE_EIGHTHS, SNARE_SIXTEENTHS, TOMS, TOMS_TRIPLET, BRUSH }

data class DrumStyle(
    val id: String,
    val category: String,
    val name: String,
    val reference: String,
    val description: String,
    val bpm: Float,
    val stepsPerBeat: Int,
    val kit: Int,
    val humanMs: Float,
    val velocityJitter: Int,
    val fill: DrumFill,
    val grooves: List<List<String>>
) {
    val beatsPerBar: Int get() = 4
    val stepsPerBar: Int get() = beatsPerBar * stepsPerBeat
}

class DrumPlan(
    val frames: LongArray,
    val notes: IntArray,
    val velocities: IntArray,
    val leadFrames: Long,
    val lengthFrames: Long
)

object Drums {
    const val KICK = 36
    const val SNARE = 38
    const val SIDE_STICK = 37
    const val CLOSED_HAT = 42
    const val PEDAL_HAT = 44
    const val OPEN_HAT = 46
    const val CRASH = 49
    const val RIDE = 51
    const val HIGH_TOM = 50
    const val MID_TOM = 47
    const val FLOOR_TOM = 43
    const val MARACAS = 70
    const val TAMBOURINE = 54
    const val STICKS = 31

    const val CATEGORY_BEATLES = "Beatles"
    const val CATEGORY_CLASSIC = "Rock clásico"
    const val CATEGORY_INDIE = "Indie"
    const val CATEGORY_BASIC = "Básicos"

    val categories = listOf(CATEGORY_BEATLES, CATEGORY_CLASSIC, CATEGORY_INDIE, CATEGORY_BASIC)

    val kits = listOf(
        DrumKit(0, "Estándar"),
        DrumKit(1, "Estándar 2"),
        DrumKit(8, "Cuarto"),
        DrumKit(16, "Power"),
        DrumKit(32, "Jazz"),
        DrumKit(40, "Escobillas"),
        DrumKit(24, "Electrónica"),
        DrumKit(25, "808/909")
    )

    private val lanes = mapOf(
        "K" to KICK,
        "S" to SNARE,
        "X" to SIDE_STICK,
        "H" to CLOSED_HAT,
        "P" to PEDAL_HAT,
        "O" to OPEN_HAT,
        "C" to CRASH,
        "R" to RIDE,
        "T1" to HIGH_TOM,
        "T2" to MID_TOM,
        "T3" to FLOOR_TOM,
        "M" to MARACAS,
        "A" to TAMBOURINE
    )

    private fun level(symbol: Char): Int = when (symbol) {
        'X' -> 118
        'x' -> 96
        'o' -> 72
        'g' -> 42
        else -> 0
    }

    val styles: List<DrumStyle> = listOf(
        DrumStyle(
            "something", CATEGORY_BEATLES, "Balada de Abbey Road", "Something, de The Beatles",
            "Balada lenta con hi-hat suave, bombo que anticipa el tercer tiempo y remates de toms al cerrar cada frase.",
            66f, 4, 1, 8f, 6, DrumFill.TOMS,
            listOf(listOf("H:o.g.o.g.o.g.o.g.", "K:X.......X.o.....", "S:....x.......x..."))
        ),
        DrumStyle(
            "face", CATEGORY_BEATLES, "Escobillas country", "I've Just Seen a Face, de The Beatles",
            "Solo tarola con escobillas en corcheas, acentuada en 2 y 4, con maracas: el acompañamiento acústico y rápido de 1965.",
            120f, 4, 40, 5f, 6, DrumFill.BRUSH,
            listOf(listOf("S:o.o.X.o.o.o.X.o.", "M:x.o.x.o.x.o.x.o."))
        ),
        DrumStyle(
            "getback", CATEGORY_BEATLES, "Redoble galopante", "Get Back, de The Beatles",
            "Tarola continua que galopa con dobles en semicorchea, acentos en 2 y 4 y bombo firme en 1 y 3.",
            125f, 4, 0, 6f, 6, DrumFill.SNARE_SIXTEENTHS,
            listOf(listOf("S:o.ooX.ooo.ooX.oo", "K:X.......X.......", "P:....x.......x..."))
        ),
        DrumStyle(
            "darling", CATEGORY_BEATLES, "Doo-wop en 12/8", "Oh! Darling, de The Beatles",
            "Balada de rhythm and blues en tresillos: hi-hat en los doce tiempos, tarola en 2 y 4 y remates en tresillo.",
            58f, 3, 1, 9f, 6, DrumFill.TOMS_TRIPLET,
            listOf(listOf("H:xooxooxooxoo", "K:X.....x.o...", "S:...X.....X.."))
        ),
        DrumStyle(
            "sunshine", CATEGORY_CLASSIC, "Toms tribales", "Sunshine of Your Love, de Cream",
            "El acento cae en 1 y 3 sobre el tom de piso y el bombo, en lugar del golpe habitual en 2 y 4.",
            116f, 4, 0, 6f, 6, DrumFill.TOMS,
            listOf(listOf("T3:X.......X.......", "K:X.......X.......", "T2:....o.......o...", "P:....x.......x..."))
        ),
        DrumStyle(
            "rocknroll", CATEGORY_CLASSIC, "Rock and roll de los 70", "Rock and Roll, de Led Zeppelin",
            "Corcheas rápidas en el hi-hat, bombo sincopado, tarola potente y platillo marcando cada par de compases.",
            170f, 4, 16, 5f, 6, DrumFill.SNARE_SIXTEENTHS,
            listOf(
                listOf("C:x...............", "H:..x.x.x.x.x.x.x.", "K:X.x...x.X.x.....", "S:....X.......X..."),
                listOf("H:x.x.x.x.x.x.x.x.", "K:X.x...x.X.x.....", "S:....X.......X...")
            )
        ),
        DrumStyle(
            "cadabra", CATEGORY_CLASSIC, "Hard rock setentero", "Sabbra Cadabra, de Black Sabbath",
            "Batería rápida y suelta con raíz de jazz: hi-hat abierto a medias, bombo empujando y notas fantasma en la tarola.",
            164f, 4, 16, 7f, 7, DrumFill.TOMS,
            listOf(listOf("H:x.o.x.o.x.o.x.o.", "K:X.....X.X.x.....", "S:....X..g....X..g"))
        ),
        DrumStyle(
            "schizoid", CATEGORY_CLASSIC, "Heavy progresivo", "21st Century Schizoid Man, de King Crimson",
            "Ride con ataque de jazz sobre un bombo sincopado y pesado, con espacio para remates largos.",
            112f, 4, 0, 6f, 6, DrumFill.TOMS,
            listOf(listOf("R:x.o.x.o.x.o.x.o.", "K:X..x..x...X.....", "S:....X..g....X..."))
        ),
        DrumStyle(
            "explain", CATEGORY_INDIE, "Garage neoyorquino", "Hard to Explain, de The Strokes",
            "Seco y exacto como una caja de ritmos: corcheas parejas en el hi-hat y tarola corta, sin variaciones de dinámica.",
            165f, 4, 0, 0f, 0, DrumFill.SNARE_EIGHTHS,
            listOf(listOf("H:x.x.x.x.x.x.x.x.", "K:X.....x.X.......", "S:....X.......X..."))
        ),
        DrumStyle(
            "someday", CATEGORY_INDIE, "Indie de los 2000", "Someday, de The Strokes",
            "Rock de corcheas relajado con acentos en el hi-hat, bombo con anticipaciones y hi-hat abierto al final de cada frase.",
            106f, 4, 8, 6f, 6, DrumFill.TOMS,
            listOf(
                listOf("H:x.o.x.o.x.o.x.o.", "K:X..o....X.x.....", "S:....X.......X..."),
                listOf("H:x.o.x.o.x.o.x...", "O:..............x.", "K:X..o....X.x.....", "S:....X.......X...")
            )
        ),
        DrumStyle(
            "rock", CATEGORY_BASIC, "Rock básico", "Ritmo de rock de corcheas",
            "Hi-hat en corcheas, bombo en 1 y 3 con anticipación y tarola en 2 y 4.",
            120f, 4, 0, 5f, 6, DrumFill.SNARE_SIXTEENTHS,
            listOf(listOf("H:x.o.x.o.x.o.x.o.", "K:X.......X.x.....", "S:....X.......X..."))
        ),
        DrumStyle(
            "ballad", CATEGORY_BASIC, "Balada pop", "Balada lenta",
            "Acompañamiento suave para canciones lentas, con remates de toms.",
            72f, 4, 8, 7f, 6, DrumFill.TOMS,
            listOf(listOf("H:x.o.x.o.x.o.x.o.", "K:X.......X.o.....", "S:....x.......x..."))
        ),
        DrumStyle(
            "shuffle", CATEGORY_BASIC, "Shuffle de blues", "Shuffle en tresillos",
            "El balanceo del blues: hi-hat en tresillo largo-corto, bombo en 1 y 3 y tarola en 2 y 4.",
            100f, 3, 0, 6f, 6, DrumFill.TOMS_TRIPLET,
            listOf(listOf("H:x.ox.ox.ox.o", "K:X.....X.....", "S:...X.....X.."))
        ),
        DrumStyle(
            "bossa", CATEGORY_BASIC, "Bossa nova", "Bossa nova",
            "Aro de tarola con la clave de dos compases, bombo constante y hi-hat suave.",
            130f, 4, 32, 5f, 5, DrumFill.NONE,
            listOf(
                listOf("X:x..x..x...x..x..", "K:o..oo..oo..oo..o", "H:g.g.g.g.g.g.g.g."),
                listOf("X:..x..x...x..x...", "K:o..oo..oo..oo..o", "H:g.g.g.g.g.g.g.g.")
            )
        )
    )

    fun find(id: String): DrumStyle? = styles.firstOrNull { it.id == id }

    fun kitName(program: Int): String = kits.firstOrNull { it.program == program }?.name ?: "Estándar"

    fun barFrames(bpm: Float, sampleRate: Int, style: DrumStyle): Double = sampleRate * 60.0 / bpm * style.beatsPerBar

    fun leadFrames(part: DrumPart, sampleRate: Int): Long {
        val style = find(part.style) ?: return 0L
        if (!part.sticks || part.startBar <= 0) return 0L
        return (sampleRate * 60.0 / part.bpm / style.stepsPerBeat * style.stepsPerBar).roundToLong()
    }

    private fun parse(line: String, steps: Int): Pair<Int, IntArray>? {
        val split = line.indexOf(':')
        if (split <= 0) return null
        val note = lanes[line.substring(0, split)] ?: return null
        val pattern = line.substring(split + 1)
        return note to IntArray(steps) { i -> if (i < pattern.length) level(pattern[i]) else 0 }
    }

    private fun fillHits(style: DrumStyle, from: Int): List<Triple<Int, Int, Int>> {
        val steps = style.stepsPerBar
        val count = steps - from
        if (count <= 0) return emptyList()
        val result = mutableListOf<Triple<Int, Int, Int>>()
        fun ramp(i: Int, low: Int, high: Int) = low + (high - low) * i / maxOf(1, count - 1)
        when (style.fill) {
            DrumFill.NONE -> Unit
            DrumFill.SNARE_EIGHTHS -> {
                var i = 0
                val stride = maxOf(1, style.stepsPerBeat / 2)
                while (i < count) {
                    result += Triple(from + i, SNARE, ramp(i, 84, 120))
                    i += stride
                }
                result += Triple(from, KICK, 104)
            }
            DrumFill.SNARE_SIXTEENTHS -> {
                for (i in 0 until count) result += Triple(from + i, SNARE, ramp(i, 70, 120))
                result += Triple(from, KICK, 104)
                result += Triple(from + count / 2, KICK, 100)
            }
            DrumFill.TOMS, DrumFill.TOMS_TRIPLET -> {
                val drums = listOf(SNARE, HIGH_TOM, MID_TOM, FLOOR_TOM)
                for (i in 0 until count) {
                    val zone = (i * drums.size) / count
                    result += Triple(from + i, drums[zone], ramp(i, 86, 118))
                }
                result += Triple(from, KICK, 100)
                result += Triple(steps - 1, KICK, 106)
            }
            DrumFill.BRUSH -> {
                for (i in 0 until count) result += Triple(from + i, SNARE, if (i % 2 == 0) 90 else 64)
            }
        }
        return result
    }

    fun plan(part: DrumPart, sampleRate: Int): DrumPlan? {
        val style = find(part.style) ?: return null
        val bars = part.bars.coerceIn(1, 999)
        val steps = style.stepsPerBar
        val stepFrames = sampleRate * 60.0 / part.bpm / style.stepsPerBeat
        val lead = leadFrames(part, sampleRate)
        val random = Random(part.seed * 7919 + part.startBar * 31 + style.id.hashCode())
        val hits = mutableListOf<Triple<Long, Int, Int>>()
        val ride = setOf(CLOSED_HAT, OPEN_HAT, RIDE, PEDAL_HAT)
        fun add(stepIndex: Long, note: Int, velocity: Int, steady: Boolean) {
            val jitter = if (style.humanMs > 0f && !steady) {
                val g = (random.nextDouble() + random.nextDouble() + random.nextDouble() - 1.5) / 1.5
                g * style.humanMs * sampleRate / 1000.0
            } else 0.0
            val v = if (style.velocityJitter > 0) velocity + random.nextInt(-style.velocityJitter, style.velocityJitter + 1) else velocity
            val frame = (lead + stepIndex * stepFrames + jitter).roundToLong().coerceAtLeast(0L)
            hits += Triple(frame, note, v.coerceIn(1, 127))
        }
        if (lead > 0L) {
            for (beat in 0 until style.beatsPerBar) {
                val frame = (beat * style.stepsPerBeat * stepFrames).roundToLong()
                hits += Triple(frame, STICKS, if (beat == 0) 110 else 96)
            }
        }
        val parsed = style.grooves.map { bar -> bar.mapNotNull { parse(it, steps) } }
        var previousFill = false
        for (bar in 0 until bars) {
            val base = bar.toLong() * steps
            val last = bar == bars - 1
            val fill = style.fill != DrumFill.NONE &&
                ((part.fillEvery > 0 && (bar + 1) % part.fillEvery == 0 && (!last || part.ending)) || (last && part.ending))
            val half = if (fill) steps / 2 else steps
            val crash = (bar == 0 && part.crashStart) || (bar > 0 && previousFill && style.fill != DrumFill.NONE && style.fill != DrumFill.BRUSH)
            val groove = parsed[bar % parsed.size]
            for ((note, levels) in groove) {
                for (step in 0 until half) {
                    val velocity = levels[step]
                    if (velocity <= 0) continue
                    if (crash && step == 0 && note in ride) continue
                    add(base + step, note, velocity, step == 0 && note == KICK)
                }
            }
            if (crash && style.fill != DrumFill.BRUSH) {
                add(base, CRASH, 112, true)
                if (groove.none { it.first == KICK && it.second[0] > 0 }) add(base, KICK, 104, true)
            }
            if (fill) fillHits(style, half).forEach { (step, note, velocity) -> add(base + step, note, velocity, false) }
            previousFill = fill
        }
        var tailStart = bars.toLong() * steps
        if (part.ending) {
            if (style.fill == DrumFill.BRUSH) {
                add(tailStart, SNARE, 110, true)
            } else {
                add(tailStart, CRASH, 118, true)
                add(tailStart, KICK, 112, true)
            }
            tailStart += 1
        }
        val length = (lead + tailStart * stepFrames + 3.0 * sampleRate).roundToLong()
        val sorted = hits.sortedBy { it.first }
        return DrumPlan(
            LongArray(sorted.size) { sorted[it].first },
            IntArray(sorted.size) { sorted[it].second },
            IntArray(sorted.size) { sorted[it].third },
            lead,
            length
        )
    }

    fun barsToCover(startFrame: Long, endFrame: Long, bpm: Float, sampleRate: Int, style: DrumStyle): Int {
        val bar = barFrames(bpm, sampleRate, style)
        if (bar <= 0.0 || endFrame <= startFrame) return 0
        return ceil((endFrame - startFrame) / bar).toInt()
    }
}
