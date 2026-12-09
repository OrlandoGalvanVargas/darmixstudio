    package com.darmix.darmixstudio.data

import kotlinx.serialization.Serializable
import kotlin.math.ln
import kotlin.math.pow

@Serializable
data class TrackEffects(
    val enabled: Boolean = true,
    val style: String = EffectStyle.NATURAL,
    val instrument: Int = GUITAR_ORIGINAL,
    val instrumentAmount: Float = 1f,
    val gate: Boolean = false,
    val gateDb: Float = -60f,
    val compressor: Boolean = false,
    val compressorAmount: Float = 0.4f,
    val pedal: Int = PEDAL_OFF,
    val pedalDrive: Float = 0.5f,
    val pedalTone: Float = 0.5f,
    val pedalLevel: Float = 0.5f,
    val amp: Int = AMP_OFF,
    val ampGain: Float = 0.4f,
    val ampBass: Float = 0.5f,
    val ampMid: Float = 0.5f,
    val ampTreble: Float = 0.5f,
    val ampPresence: Float = 0.5f,
    val ampLevelDb: Float = 0f,
    val modulation: Int = MOD_OFF,
    val modRate: Float = 0.6f,
    val modDepth: Float = 0.45f,
    val modMix: Float = 0.5f,
    val delay: Int = DELAY_OFF,
    val delaySync: Int = SYNC_EIGHTH_DOTTED,
    val delayMs: Float = 380f,
    val delayFeedback: Float = 0.3f,
    val delayMix: Float = 0.22f,
    val bassMode: Boolean = false,
    val bassModel: Int = BASS_PRECISION,
    val bassSub: Float = 0.4f,
    val bassAttack: Float = 0.3f,
    val bassPedal: Int = BASS_PEDAL_OFF,
    val bassPedalDrive: Float = 0.5f,
    val bassPedalBlend: Float = 0.5f,
    val bassAmp: Int = BASS_AMP_DIRECT,
    val bassAmpDrive: Float = 0.3f,
    val bassLow: Float = 0.5f,
    val bassMid: Float = 0.5f,
    val bassHigh: Float = 0.5f,
    val bassLevelDb: Float = 0f,
    val voiceMode: Boolean = false,
    val voice: Int = VOICE_GRAND_PIANO,
    val voiceOctave: Int = 0,
    val voiceSensitivity: Float = 0.5f,
    val voiceDynamics: Float = 0.5f,
    val voiceLevelDb: Float = 0f,
    val voiceBlend: Float = 0f,
    val voiceTune: Int = 0,
    val vocalMode: Boolean = false,
    val vocalTune: Boolean = true,
    val vocalKey: Int = 0,
    val vocalScale: Int = VOCAL_SCALE_KEY,
    val vocalAmount: Float = 0.8f,
    val vocalSpeed: Float = 40f,
    val vocalClarity: Float = 0.55f,
    val vocalBody: Float = 0.45f,
    val vocalDeess: Float = 0.4f,
    val vocalComp: Float = 0.5f,
    val vocalLevelDb: Float = 0f
) {
    val hasAny: Boolean
        get() = vocalMode || voiceMode || bassMode || instrument != GUITAR_ORIGINAL || gate || compressor || pedal != PEDAL_OFF || amp != AMP_OFF ||
                modulation != MOD_OFF || delay != DELAY_OFF

    val active: Boolean get() = enabled && hasAny

    val needsOctave: Boolean get() = active && !bassMode && !voiceMode && !vocalMode && (instrument == GUITAR_TWELVE_ACOUSTIC || instrument == GUITAR_RICKENBACKER)

    val needsBass: Boolean get() = active && bassMode && !voiceMode && !vocalMode

    val needsVoice: Boolean get() = active && voiceMode && !vocalMode

    val needsVocal: Boolean get() = active && vocalMode && vocalTune

    val kind: Int get() = if (vocalMode) KIND_VOCAL else if (voiceMode) KIND_VOICE else if (bassMode) KIND_BASS else KIND_GUITAR

    val isElectric: Boolean get() = instrument >= GUITAR_STRAT

    fun delayMillis(bpm: Float): Float {
        val beat = 60000f / bpm.coerceAtLeast(30f)
        val value = when (delaySync) {
            SYNC_QUARTER -> beat
            SYNC_EIGHTH_DOTTED -> beat * 0.75f
            SYNC_EIGHTH -> beat * 0.5f
            SYNC_SIXTEENTH -> beat * 0.25f
            else -> delayMs
        }
        return if (delay == DELAY_REVERSE) value.coerceIn(80f, 1200f) else value.coerceIn(20f, 2500f)
    }

    fun tailSeconds(bpm: Float): Float {
        if (!active || delay == DELAY_OFF) return 0f
        val seconds = delayMillis(bpm) / 1000f
        val feedback = delayFeedback.coerceIn(0f, 0.95f)
        val repeats = if (feedback > 0.01f) (ln(0.001) / ln(feedback.toDouble())).toFloat() else 1f
        return (seconds * (repeats + 1f)).coerceAtMost(12f)
    }

    fun modRateHz(): Float = when (modulation) {
        MOD_TREMOLO -> 12f.pow(modRate)
        MOD_ROTARY -> 0.8f + 5.9f * modRate
        else -> 0.05f * 100f.pow(modRate)
    }

    fun toNative(bpm: Float): FloatArray {
        if (!active) return FloatArray(NATIVE_COUNT)
        return floatArrayOf(
            instrument.toFloat(),
            instrumentAmount,
            if (gate) 1f else 0f,
            gateDb,
            if (compressor) 1f else 0f,
            compressorAmount,
            pedal.toFloat(),
            pedalDrive,
            pedalTone,
            pedalLevel,
            amp.toFloat(),
            ampGain,
            ampBass,
            ampMid,
            ampTreble,
            ampPresence,
            ampLevelDb,
            modulation.toFloat(),
            modRate,
            modDepth,
            modMix,
            delay.toFloat(),
            delayMillis(bpm),
            delayFeedback,
            delayMix,
            if (bassMode) 1f else 0f,
            bassModel.toFloat(),
            bassSub,
            bassAttack,
            bassPedal.toFloat(),
            bassPedalDrive,
            bassPedalBlend,
            bassAmp.toFloat(),
            bassAmpDrive,
            bassLow,
            bassMid,
            bassHigh,
            bassLevelDb,
            if (voiceMode) 1f else 0f,
            voice.toFloat(),
            voiceOctave.toFloat(),
            voiceSensitivity,
            voiceDynamics,
            voiceLevelDb,
            voiceBlend,
            voiceTune.toFloat(),
            if (vocalMode) 1f else 0f,
            if (vocalTune) 1f else 0f,
            vocalKey.toFloat(),
            vocalScale.toFloat(),
            vocalAmount,
            vocalSpeed,
            vocalClarity,
            vocalBody,
            vocalDeess,
            vocalComp,
            vocalLevelDb
        )
    }

    fun withKind(kind: Int): TrackEffects {
        if (kind == this.kind) return this
        return when (kind) {
            KIND_VOCAL -> copy(vocalMode = true, voiceMode = false, bassMode = false, gate = false, compressor = false, style = EffectStyle.CUSTOM)
            KIND_VOICE -> copy(vocalMode = false, voiceMode = true, bassMode = false, gate = false, compressor = false, style = EffectStyle.CUSTOM)
            KIND_BASS -> copy(vocalMode = false, voiceMode = false, bassMode = true, style = EffectStyle.CUSTOM)
            else -> copy(vocalMode = false, voiceMode = false, bassMode = false, style = EffectStyle.CUSTOM)
        }
    }

    fun withVoice(type: Int): TrackEffects {
        if (type == voice) return this
        return copy(voice = type, voiceOctave = 0, style = EffectStyle.CUSTOM)
    }

    fun withBassModel(type: Int): TrackEffects {
        if (type == bassModel) return this
        val attack = when (type) {
            BASS_ACTIVE -> 0.6f
            BASS_RICKENBACKER, BASS_JAZZ -> 0.4f
            BASS_UPRIGHT, BASS_HOFNER -> 0.2f
            else -> 0.3f
        }
        return copy(bassModel = type, bassAttack = attack, style = EffectStyle.CUSTOM)
    }

    fun withBassPedal(type: Int): TrackEffects {
        if (type == bassPedal) return this
        val (drive, blend) = when (type) {
            BASS_PEDAL_OVERDRIVE -> 0.4f to 0.5f
            BASS_PEDAL_FUZZ -> 0.7f to 0.5f
            BASS_PEDAL_MUFF -> 0.6f to 0.7f
            else -> bassPedalDrive to bassPedalBlend
        }
        return copy(bassPedal = type, bassPedalDrive = drive, bassPedalBlend = blend, style = EffectStyle.CUSTOM)
    }

    fun withBassAmp(type: Int): TrackEffects {
        if (type == bassAmp) return this
        val drive = when (type) {
            BASS_AMP_TUBE -> 0.25f
            BASS_AMP_SVT -> 0.4f
            else -> 0f
        }
        return copy(bassAmp = type, bassAmpDrive = drive, bassLow = 0.5f, bassMid = 0.5f, bassHigh = 0.5f, style = EffectStyle.CUSTOM)
    }

    fun custom(): TrackEffects = copy(style = EffectStyle.CUSTOM)

    fun withInstrument(type: Int): TrackEffects {
        if (type == instrument) return this
        val base = copy(instrument = type, instrumentAmount = 1f, style = EffectStyle.CUSTOM)
        return if (type >= GUITAR_STRAT && amp == AMP_OFF) base.withAmp(AMP_TWIN).copy(style = EffectStyle.CUSTOM) else base
    }

    fun withPedal(type: Int): TrackEffects {
        if (type == pedal) return this
        val (drive, tone, level) = when (type) {
            PEDAL_SCREAMER -> Triple(0.2f, 0.5f, 0.8f)
            PEDAL_FUZZ -> Triple(0.7f, 0.5f, 0.5f)
            PEDAL_TREBLE -> Triple(0.4f, 0.5f, 0.55f)
            PEDAL_SIX_BAND -> Triple(0.6f, 0.6f, 0.7f)
            else -> Triple(pedalDrive, pedalTone, pedalLevel)
        }
        return copy(pedal = type, pedalDrive = drive, pedalTone = tone, pedalLevel = level, style = EffectStyle.CUSTOM)
    }

    fun withAmp(type: Int): TrackEffects {
        if (type == amp) return this
        val preset = ampDefaults(type)
        val highGain = type == AMP_JCM800 || type == AMP_MARK || type == AMP_RANDALL
        return copy(
            amp = type,
            ampGain = preset[0],
            ampBass = preset[1],
            ampMid = preset[2],
            ampTreble = preset[3],
            ampPresence = preset[4],
            ampLevelDb = 0f,
            gate = if (highGain) true else gate,
            gateDb = if (highGain && !gate) -58f else gateDb,
            style = EffectStyle.CUSTOM
        )
    }

    fun withModulation(type: Int): TrackEffects {
        if (type == modulation) return this
        val (rate, depth, mix) = when (type) {
            MOD_CHORUS -> Triple(0.6f, 0.45f, 0.5f)
            MOD_ENSEMBLE -> Triple(0.55f, 0.5f, 0.6f)
            MOD_FLANGER -> Triple(0.35f, 0.6f, 0.6f)
            MOD_PHASER -> Triple(0.45f, 0.6f, 0.7f)
            MOD_TREMOLO -> Triple(0.55f, 0.5f, 1f)
            MOD_DOUBLE -> Triple(0.4f, 0.4f, 0.8f)
            MOD_ROTARY -> Triple(0.05f, 0.6f, 1f)
            else -> Triple(modRate, modDepth, modMix)
        }
        return copy(modulation = type, modRate = rate, modDepth = depth, modMix = mix, style = EffectStyle.CUSTOM)
    }

    fun withDelay(type: Int): TrackEffects {
        if (type == delay) return this
        return when (type) {
            DELAY_DIGITAL -> copy(delay = type, delaySync = SYNC_EIGHTH_DOTTED, delayFeedback = 0.3f, delayMix = 0.22f, style = EffectStyle.CUSTOM)
            DELAY_TAPE -> copy(delay = type, delaySync = SYNC_QUARTER, delayFeedback = 0.35f, delayMix = 0.25f, style = EffectStyle.CUSTOM)
            DELAY_PING_PONG -> copy(delay = type, delaySync = SYNC_EIGHTH, delayFeedback = 0.4f, delayMix = 0.25f, style = EffectStyle.CUSTOM)
            DELAY_REVERSE -> copy(delay = type, delaySync = SYNC_QUARTER, delayFeedback = 0.15f, delayMix = 0.7f, style = EffectStyle.CUSTOM)
            else -> copy(delay = type, style = EffectStyle.CUSTOM)
        }
    }

    companion object {
        const val NATIVE_COUNT = 57

        const val KIND_GUITAR = 0
        const val KIND_BASS = 1
        const val KIND_VOICE = 2
        const val KIND_VOCAL = 3

        const val VOCAL_SCALE_CHROMATIC = 0
        const val VOCAL_SCALE_KEY = 1
        const val VOCAL_SCALE_MINOR = 2

        const val VOICE_GRAND_PIANO = 0
        const val VOICE_BRIGHT_PIANO = 1
        const val VOICE_PIANO_STRINGS = 2
        const val VOICE_RHODES = 3
        const val VOICE_RHODES_CHORUS = 4
        const val VOICE_FM_PIANO = 5
        const val VOICE_HARPSICHORD = 6
        const val VOICE_CLAVINET = 7
        const val VOICE_CELESTA = 8
        const val VOICE_MUSIC_BOX = 9
        const val VOICE_HAMMOND = 10
        const val VOICE_PERC_ORGAN = 11
        const val VOICE_ROCK_ORGAN = 12
        const val VOICE_PIPE_ORGAN = 13
        const val VOICE_ACCORDION = 14
        const val VOICE_HARMONICA = 15
        const val VOICE_VIBRAPHONE = 16
        const val VOICE_MARIMBA = 17
        const val VOICE_XYLOPHONE = 18
        const val VOICE_BELLS = 19
        const val VOICE_KALIMBA = 20
        const val VOICE_STEEL_DRUMS = 21
        const val VOICE_VIOLIN = 22
        const val VOICE_CELLO = 23
        const val VOICE_STRINGS = 24
        const val VOICE_SLOW_STRINGS = 25
        const val VOICE_PIZZICATO = 26
        const val VOICE_HARP = 27
        const val VOICE_ORCHESTRA = 28
        const val VOICE_TRUMPET = 29
        const val VOICE_MUTED_TRUMPET = 30
        const val VOICE_TROMBONE = 31
        const val VOICE_FRENCH_HORN = 32
        const val VOICE_BRASS = 33
        const val VOICE_ALTO_SAX = 34
        const val VOICE_TENOR_SAX = 35
        const val VOICE_CLARINET = 36
        const val VOICE_FLUTE = 37
        const val VOICE_PAN_FLUTE = 38
        const val VOICE_CHOIR = 39
        const val VOICE_OOHS = 40
        const val VOICE_SQUARE_LEAD = 41
        const val VOICE_WARM_PAD = 42
        const val VOICE_POLYSYNTH = 43
        const val VOICE_STEEL_GUITAR = 44
        const val VOICE_TWELVE_GUITAR = 45
        const val VOICE_JAZZ_GUITAR = 46
        const val VOICE_CLEAN_GUITAR = 47
        const val VOICE_CHORUS_GUITAR = 48
        const val VOICE_MUTED_GUITAR = 49
        const val VOICE_FUNK_GUITAR = 50
        const val VOICE_OVERDRIVE_GUITAR = 51
        const val VOICE_DISTORTION_GUITAR = 52
        const val VOICE_HARMONICS = 53
        const val VOICE_UKULELE = 54
        const val VOICE_MANDOLIN = 55
        const val VOICE_BANJO = 56
        const val VOICE_SITAR = 57
        const val VOICE_HAWAIIAN_GUITAR = 58
        const val VOICE_UPRIGHT_BASS = 59
        const val VOICE_FINGER_BASS = 60
        const val VOICE_PICK_BASS = 61
        const val VOICE_FRETLESS_BASS = 62
        const val VOICE_SLAP_BASS = 63
        const val VOICE_SYNTH_BASS = 64
        const val VOICE_SYNTH_BASS_2 = 65
        const val VOICE_ACID_BASS = 66

        const val BASS_PRECISION = 0
        const val BASS_JAZZ = 1
        const val BASS_HOFNER = 2
        const val BASS_RICKENBACKER = 3
        const val BASS_SIX = 4
        const val BASS_ACTIVE = 5
        const val BASS_UPRIGHT = 6
        const val BASS_ACOUSTIC = 7

        const val BASS_PEDAL_OFF = 0
        const val BASS_PEDAL_OVERDRIVE = 1
        const val BASS_PEDAL_FUZZ = 2
        const val BASS_PEDAL_MUFF = 3

        const val BASS_AMP_DIRECT = 0
        const val BASS_AMP_TUBE = 1
        const val BASS_AMP_SVT = 2

        const val GUITAR_ORIGINAL = 0
        const val GUITAR_DREADNOUGHT = 1
        const val GUITAR_TWELVE_ACOUSTIC = 2
        const val GUITAR_JUMBO = 3
        const val GUITAR_CONCERT = 4
        const val GUITAR_ROUND_SHOULDER = 5
        const val GUITAR_AUDITORIUM = 6
        const val GUITAR_STRAT = 7
        const val GUITAR_TELE = 8
        const val GUITAR_LES_PAUL = 9
        const val GUITAR_CASINO = 10
        const val GUITAR_RICKENBACKER = 11
        const val GUITAR_FLYING_V = 12
        const val GUITAR_DEAN_ML = 13
        const val GUITAR_ACTIVE = 14

        const val PEDAL_OFF = 0
        const val PEDAL_SCREAMER = 1
        const val PEDAL_FUZZ = 2
        const val PEDAL_TREBLE = 3
        const val PEDAL_SIX_BAND = 4

        const val AMP_OFF = 0
        const val AMP_TAPE = 1
        const val AMP_TWIN = 2
        const val AMP_JCM800 = 3
        const val AMP_MARK = 4
        const val AMP_AC30 = 5
        const val AMP_BASSMAN = 6
        const val AMP_RANDALL = 7
        const val AMP_JC120 = 8

        const val MOD_OFF = 0
        const val MOD_CHORUS = 1
        const val MOD_ENSEMBLE = 2
        const val MOD_FLANGER = 3
        const val MOD_PHASER = 4
        const val MOD_TREMOLO = 5
        const val MOD_DOUBLE = 6
        const val MOD_ROTARY = 7

        const val DELAY_OFF = 0
        const val DELAY_DIGITAL = 1
        const val DELAY_TAPE = 2
        const val DELAY_PING_PONG = 3
        const val DELAY_REVERSE = 4

        const val SYNC_FREE = 0
        const val SYNC_QUARTER = 1
        const val SYNC_EIGHTH_DOTTED = 2
        const val SYNC_EIGHTH = 3
        const val SYNC_SIXTEENTH = 4

        fun ampDefaults(type: Int): FloatArray = when (type) {
            AMP_TAPE -> floatArrayOf(0.4f, 0.5f, 0.5f, 0.5f, 0.5f)
            AMP_TWIN -> floatArrayOf(0.3f, 0.45f, 0.5f, 0.6f, 0.5f)
            AMP_JCM800 -> floatArrayOf(0.55f, 0.5f, 0.6f, 0.6f, 0.55f)
            AMP_MARK -> floatArrayOf(0.6f, 0.3f, 0.3f, 0.55f, 0.4f)
            AMP_AC30 -> floatArrayOf(0.4f, 0.4f, 0.5f, 0.65f, 0.5f)
            AMP_BASSMAN -> floatArrayOf(0.45f, 0.45f, 0.55f, 0.6f, 0.5f)
            AMP_RANDALL -> floatArrayOf(0.8f, 0.7f, 0.3f, 0.75f, 0.65f)
            AMP_JC120 -> floatArrayOf(0f, 0.5f, 0.5f, 0.55f, 0.5f)
            else -> floatArrayOf(0.4f, 0.5f, 0.5f, 0.5f, 0.5f)
        }
    }
}

data class VoiceInfo(val id: Int, val family: String, val name: String, val note: String, val mono: Boolean = false) {
    val bass: Boolean get() = family == Voices.FAMILY_BASSES
}

object Voices {
    const val FAMILY_KEYS = "Pianos"
    const val FAMILY_ORGANS = "Órganos y fuelles"
    const val FAMILY_MALLETS = "Percusión afinada"
    const val FAMILY_STRINGS = "Cuerdas"
    const val FAMILY_BRASS = "Metales"
    const val FAMILY_WINDS = "Maderas"
    const val FAMILY_SYNTH = "Voces y sintetizadores"
    const val FAMILY_GUITARS = "Guitarras"
    const val FAMILY_BASSES = "Bajos"

    val families = listOf(FAMILY_KEYS, FAMILY_ORGANS, FAMILY_MALLETS, FAMILY_STRINGS, FAMILY_BRASS, FAMILY_WINDS, FAMILY_GUITARS, FAMILY_BASSES, FAMILY_SYNTH)

    val all = listOf(
        VoiceInfo(TrackEffects.VOICE_GRAND_PIANO, FAMILY_KEYS, "Piano de cola", "Piano de concierto muestreado nota por nota, con su resonancia y respuesta a la fuerza con que tocas."),
        VoiceInfo(TrackEffects.VOICE_BRIGHT_PIANO, FAMILY_KEYS, "Piano brillante", "Piano con más ataque y agudos, el de muchas grabaciones de pop y rock."),
        VoiceInfo(TrackEffects.VOICE_PIANO_STRINGS, FAMILY_KEYS, "Piano y cuerdas", "Piano con una capa suave de cuerdas que sostiene los acordes."),
        VoiceInfo(TrackEffects.VOICE_RHODES, FAMILY_KEYS, "Rhodes", "Piano eléctrico de lengüetas: cálido en suave y con mordida cuando tocas fuerte."),
        VoiceInfo(TrackEffects.VOICE_RHODES_CHORUS, FAMILY_KEYS, "Rhodes con chorus", "El mismo piano eléctrico con chorus, el sonido de las baladas de los 70 y 80."),
        VoiceInfo(TrackEffects.VOICE_FM_PIANO, FAMILY_KEYS, "Piano eléctrico FM", "Piano eléctrico digital de los 80, brillante y con campanilla."),
        VoiceInfo(TrackEffects.VOICE_HARPSICHORD, FAMILY_KEYS, "Clavecín", "Cuerdas pulsadas del barroco; no cambia de volumen con la fuerza."),
        VoiceInfo(TrackEffects.VOICE_CLAVINET, FAMILY_KEYS, "Clavinet", "Teclado de cuerdas percutidas con sonido funky y percusivo."),
        VoiceInfo(TrackEffects.VOICE_CELESTA, FAMILY_KEYS, "Celesta", "Láminas metálicas con teclado, delicadas y brillantes."),
        VoiceInfo(TrackEffects.VOICE_MUSIC_BOX, FAMILY_KEYS, "Caja de música", "Púas metálicas pequeñas; suena una octava arriba de lo que tocas."),
        VoiceInfo(TrackEffects.VOICE_HAMMOND, FAMILY_ORGANS, "Órgano Hammond", "Órgano de ruedas fónicas. Combínalo con la modulación Leslie."),
        VoiceInfo(TrackEffects.VOICE_PERC_ORGAN, FAMILY_ORGANS, "Hammond percusivo", "Hammond con el clic de percusión al inicio de cada nota, típico del jazz y del rock de los 60."),
        VoiceInfo(TrackEffects.VOICE_ROCK_ORGAN, FAMILY_ORGANS, "Órgano de rock", "Hammond con todos los registros abiertos y algo de saturación."),
        VoiceInfo(TrackEffects.VOICE_PIPE_ORGAN, FAMILY_ORGANS, "Órgano de tubos", "Órgano de iglesia con registros de flauta y principal."),
        VoiceInfo(TrackEffects.VOICE_ACCORDION, FAMILY_ORGANS, "Acordeón", "Acordeón de lengüetas con el ligero batimiento del fuelle."),
        VoiceInfo(TrackEffects.VOICE_HARMONICA, FAMILY_ORGANS, "Armónica", "Armónica de blues. Toca una nota a la vez; en acordes se queda con la más aguda.", mono = true),
        VoiceInfo(TrackEffects.VOICE_VIBRAPHONE, FAMILY_MALLETS, "Vibráfono", "Láminas de metal con resonadores y su vibrato característico."),
        VoiceInfo(TrackEffects.VOICE_MARIMBA, FAMILY_MALLETS, "Marimba", "Láminas de madera con resonadores, cálida y redonda."),
        VoiceInfo(TrackEffects.VOICE_XYLOPHONE, FAMILY_MALLETS, "Xilófono", "Madera dura, corta y brillante."),
        VoiceInfo(TrackEffects.VOICE_BELLS, FAMILY_MALLETS, "Campanas tubulares", "Campanas de orquesta; mejor en melodías lentas."),
        VoiceInfo(TrackEffects.VOICE_KALIMBA, FAMILY_MALLETS, "Kalimba", "Piano de pulgar africano, suave y percusivo."),
        VoiceInfo(TrackEffects.VOICE_STEEL_DRUMS, FAMILY_MALLETS, "Steel drum", "Tambor metálico del Caribe."),
        VoiceInfo(TrackEffects.VOICE_VIOLIN, FAMILY_STRINGS, "Violín", "Violín solista. Sigue la melodía; en acordes se queda con la nota más aguda.", mono = true),
        VoiceInfo(TrackEffects.VOICE_CELLO, FAMILY_STRINGS, "Violonchelo", "Chelo solista una octava abajo, ideal para líneas lentas.", mono = true),
        VoiceInfo(TrackEffects.VOICE_STRINGS, FAMILY_STRINGS, "Cuerdas de orquesta", "Sección de cuerdas completa con ataque rápido."),
        VoiceInfo(TrackEffects.VOICE_SLOW_STRINGS, FAMILY_STRINGS, "Cuerdas lentas", "Sección de cuerdas que entra con suavidad; perfecta para acordes largos."),
        VoiceInfo(TrackEffects.VOICE_PIZZICATO, FAMILY_STRINGS, "Pizzicato", "Cuerdas de orquesta pulsadas con los dedos."),
        VoiceInfo(TrackEffects.VOICE_HARP, FAMILY_STRINGS, "Arpa", "Arpa de concierto; los arpegios suenan muy naturales."),
        VoiceInfo(TrackEffects.VOICE_ORCHESTRA, FAMILY_STRINGS, "Orquesta completa", "Cuerdas, maderas y metales juntos, para un sonido de película."),
        VoiceInfo(TrackEffects.VOICE_TRUMPET, FAMILY_BRASS, "Trompeta", "Trompeta solista. Toca una nota a la vez; en acordes se queda con la más aguda.", mono = true),
        VoiceInfo(TrackEffects.VOICE_MUTED_TRUMPET, FAMILY_BRASS, "Trompeta con sordina", "Trompeta con sordina harmon, el sonido del jazz íntimo.", mono = true),
        VoiceInfo(TrackEffects.VOICE_TROMBONE, FAMILY_BRASS, "Trombón", "Trombón solista en su registro medio y grave.", mono = true),
        VoiceInfo(TrackEffects.VOICE_FRENCH_HORN, FAMILY_BRASS, "Corno francés", "Corno solista, redondo y lejano.", mono = true),
        VoiceInfo(TrackEffects.VOICE_BRASS, FAMILY_BRASS, "Sección de metales", "Trompetas, trombones y saxofones juntos; los acordes suenan como una sección."),
        VoiceInfo(TrackEffects.VOICE_ALTO_SAX, FAMILY_WINDS, "Saxofón alto", "Saxofón alto solista, brillante y ágil.", mono = true),
        VoiceInfo(TrackEffects.VOICE_TENOR_SAX, FAMILY_WINDS, "Saxofón tenor", "Saxofón tenor solista, grueso y con aire.", mono = true),
        VoiceInfo(TrackEffects.VOICE_CLARINET, FAMILY_WINDS, "Clarinete", "Clarinete solista, cálido en el registro grave.", mono = true),
        VoiceInfo(TrackEffects.VOICE_FLUTE, FAMILY_WINDS, "Flauta", "Flauta traversa una octava arriba, en su registro natural.", mono = true),
        VoiceInfo(TrackEffects.VOICE_PAN_FLUTE, FAMILY_WINDS, "Flauta de pan", "Flauta de caña con mucho aire, como la zampoña andina.", mono = true),
        VoiceInfo(TrackEffects.VOICE_CHOIR, FAMILY_SYNTH, "Coro", "Coro mixto cantando «ah»."),
        VoiceInfo(TrackEffects.VOICE_OOHS, FAMILY_SYNTH, "Voces «uh»", "Voces suaves con la boca cerrada, para fondos."),
        VoiceInfo(TrackEffects.VOICE_SQUARE_LEAD, FAMILY_SYNTH, "Lead de sintetizador", "Onda cuadrada de sintetizador analógico para melodías.", mono = true),
        VoiceInfo(TrackEffects.VOICE_WARM_PAD, FAMILY_SYNTH, "Pad cálido", "Colchón de sintetizador lento y envolvente."),
        VoiceInfo(TrackEffects.VOICE_POLYSYNTH, FAMILY_SYNTH, "Sintetizador polifónico", "Sintetizador de los 80 para acordes con brillo."),
        VoiceInfo(TrackEffects.VOICE_STEEL_GUITAR, FAMILY_GUITARS, "Acústica de acero", "Guitarra acústica con cuerdas de acero grabada nota por nota. Para transformar tu propio sonido conservando tu toque, usa los modelos de Guitarra."),
        VoiceInfo(TrackEffects.VOICE_TWELVE_GUITAR, FAMILY_GUITARS, "Doce cuerdas", "Acústica de doce cuerdas con sus órdenes en octava."),
        VoiceInfo(TrackEffects.VOICE_JAZZ_GUITAR, FAMILY_GUITARS, "Guitarra de jazz", "Eléctrica de caja con pastilla de cuello, cálida y redonda."),
        VoiceInfo(TrackEffects.VOICE_CLEAN_GUITAR, FAMILY_GUITARS, "Eléctrica limpia", "Eléctrica de bobina simple, limpia y brillante."),
        VoiceInfo(TrackEffects.VOICE_CHORUS_GUITAR, FAMILY_GUITARS, "Eléctrica con chorus", "Eléctrica limpia con chorus, el sonido del pop de los 80."),
        VoiceInfo(TrackEffects.VOICE_MUTED_GUITAR, FAMILY_GUITARS, "Guitarra apagada", "Cuerdas apagadas con la palma, cortas y percusivas."),
        VoiceInfo(TrackEffects.VOICE_FUNK_GUITAR, FAMILY_GUITARS, "Guitarra funk", "Rasgueos cortos y secos para ritmos de funk y soul."),
        VoiceInfo(TrackEffects.VOICE_OVERDRIVE_GUITAR, FAMILY_GUITARS, "Eléctrica saturada", "Eléctrica con saturación de válvulas. En acordes completos suena menos natural que los modelos con amplificador; rinde mejor en notas sueltas y quintas."),
        VoiceInfo(TrackEffects.VOICE_DISTORTION_GUITAR, FAMILY_GUITARS, "Eléctrica distorsionada", "Distorsión fuerte para riffs y quintas. En acordes completos se recomiendan los modelos con amplificador."),
        VoiceInfo(TrackEffects.VOICE_HARMONICS, FAMILY_GUITARS, "Armónicos", "Armónicos naturales de guitarra, suaves y cristalinos."),
        VoiceInfo(TrackEffects.VOICE_UKULELE, FAMILY_GUITARS, "Ukulele", "Ukulele de cuatro cuerdas en su registro agudo."),
        VoiceInfo(TrackEffects.VOICE_MANDOLIN, FAMILY_GUITARS, "Mandolina", "Mandolina con sus cuerdas dobles, brillante y con trémolo natural."),
        VoiceInfo(TrackEffects.VOICE_BANJO, FAMILY_GUITARS, "Banjo", "Banjo de cinco cuerdas, metálico y percusivo."),
        VoiceInfo(TrackEffects.VOICE_SITAR, FAMILY_GUITARS, "Sitar", "Sitar indio con su zumbido característico, como en Norwegian Wood."),
        VoiceInfo(TrackEffects.VOICE_HAWAIIAN_GUITAR, FAMILY_GUITARS, "Guitarra hawaiana", "Guitarra de acero deslizado. Toca una nota a la vez; en acordes se queda con la más aguda.", mono = true),
        VoiceInfo(TrackEffects.VOICE_UPRIGHT_BASS, FAMILY_BASSES, "Contrabajo", "Contrabajo de jazz, una octava abajo de lo que tocas, como en el modo Bajo."),
        VoiceInfo(TrackEffects.VOICE_FINGER_BASS, FAMILY_BASSES, "Bajo con dedos", "Bajo eléctrico tocado con dedos, una octava abajo de lo que tocas, como en el modo Bajo."),
        VoiceInfo(TrackEffects.VOICE_PICK_BASS, FAMILY_BASSES, "Bajo con púa", "Bajo eléctrico con púa, con más ataque para rock."),
        VoiceInfo(TrackEffects.VOICE_FRETLESS_BASS, FAMILY_BASSES, "Bajo fretless", "Bajo sin trastes, cantado y con mucho sustain, como en el jazz fusión."),
        VoiceInfo(TrackEffects.VOICE_SLAP_BASS, FAMILY_BASSES, "Bajo slap", "Bajo con técnica de slap para funk."),
        VoiceInfo(TrackEffects.VOICE_SYNTH_BASS, FAMILY_BASSES, "Bajo sintético", "Bajo de sintetizador analógico, grueso y redondo."),
        VoiceInfo(TrackEffects.VOICE_SYNTH_BASS_2, FAMILY_BASSES, "Bajo sintético brillante", "Bajo de sintetizador con más filtro abierto, para pop y electrónica."),
        VoiceInfo(TrackEffects.VOICE_ACID_BASS, FAMILY_BASSES, "Bajo acid", "Bajo de sintetizador resonante al estilo del TB-303.")
    )

    fun find(id: Int): VoiceInfo = all.firstOrNull { it.id == id } ?: all.first()
}

data class EffectStyle(
    val id: String,
    val category: String,
    val name: String,
    val description: String,
    val effects: TrackEffects,
    val bass: Boolean = false,
    val voice: Boolean = false,
    val vocal: Boolean = false
) {
    val kind: Int get() = if (vocal) TrackEffects.KIND_VOCAL else if (voice) TrackEffects.KIND_VOICE else if (bass) TrackEffects.KIND_BASS else TrackEffects.KIND_GUITAR

    companion object {
        const val NATURAL = "natural"
        const val CUSTOM = "personalizado"

        const val CATEGORY_ACOUSTIC = "Acústicas"
        const val CATEGORY_BEATLES = "Beatles"
        const val CATEGORY_SCORPIONS = "Scorpions"
        const val CATEGORY_METALLICA = "Metallica"
        const val CATEGORY_PANTERA = "Pantera"
        const val CATEGORY_GENRES = "Géneros"

        val categories = listOf(CATEGORY_ACOUSTIC, CATEGORY_BEATLES, CATEGORY_SCORPIONS, CATEGORY_METALLICA, CATEGORY_PANTERA, CATEGORY_GENRES)

        const val CATEGORY_HARD_ROCK = "Hard rock y metal"

        val bassCategories = listOf(CATEGORY_BEATLES, CATEGORY_HARD_ROCK, CATEGORY_GENRES)

        const val CATEGORY_KEYS = "Teclados"
        const val CATEGORY_ORCHESTRA = "Orquesta y vientos"
        const val CATEGORY_SYNTH = "Ambientes"
        const val CATEGORY_GUITAR_BASS = "Guitarras y bajos"

        val voiceCategories = listOf(CATEGORY_KEYS, CATEGORY_ORCHESTRA, CATEGORY_GUITAR_BASS, CATEGORY_SYNTH)

        const val CATEGORY_VOCAL = "Voz"

        val vocalCategories = listOf(CATEGORY_VOCAL)

        fun categoriesFor(kind: Int): List<String> = when (kind) {
            TrackEffects.KIND_VOCAL -> vocalCategories
            TrackEffects.KIND_VOICE -> voiceCategories
            TrackEffects.KIND_BASS -> bassCategories
            else -> categories
        }

        private val base = TrackEffects()

        private fun TrackEffects.withAmpModel(type: Int, gain: Float? = null, bass: Float? = null, mid: Float? = null, treble: Float? = null, presence: Float? = null, level: Float = 0f): TrackEffects {
            val d = TrackEffects.ampDefaults(type)
            val highGain = type == TrackEffects.AMP_JCM800 || type == TrackEffects.AMP_MARK || type == TrackEffects.AMP_RANDALL
            return copy(
                amp = type,
                ampGain = gain ?: d[0],
                ampBass = bass ?: d[1],
                ampMid = mid ?: d[2],
                ampTreble = treble ?: d[3],
                ampPresence = presence ?: d[4],
                ampLevelDb = level,
                gate = highGain || gate,
                gateDb = if (highGain) -58f else gateDb
            )
        }

        private fun style(id: String, category: String, name: String, description: String, build: TrackEffects.() -> TrackEffects) =
            EffectStyle(id, category, name, description, base.build().copy(style = id))

        private fun bassStyle(id: String, category: String, name: String, description: String, build: TrackEffects.() -> TrackEffects) =
            EffectStyle(id, category, name, description, base.copy(bassMode = true).build().copy(style = id, bassMode = true), bass = true)

        private fun voiceStyle(id: String, category: String, name: String, description: String, build: TrackEffects.() -> TrackEffects) =
            EffectStyle(id, category, name, description, base.copy(voiceMode = true).build().copy(style = id, voiceMode = true, bassMode = false), voice = true)

        private fun vocalStyle(id: String, name: String, description: String, build: TrackEffects.() -> TrackEffects) =
            EffectStyle(id, CATEGORY_VOCAL, name, description, base.copy(vocalMode = true).build().copy(style = id, vocalMode = true, voiceMode = false, bassMode = false), vocal = true)

        val all: List<EffectStyle> = listOf(
            EffectStyle(NATURAL, CATEGORY_GENRES, "Natural", "La guitarra tal como quedó después de la limpieza, sin efectos.", base),

            style("dread", CATEGORY_ACOUSTIC, "Dreadnought de acero", "Caja grande con cuerdas de acero, al estilo de una Martin D-28: graves amplios, medios despejados y agudos brillantes.") {
                copy(instrument = TrackEffects.GUITAR_DREADNOUGHT, compressor = true, compressorAmount = 0.3f)
            },
            style("jumbo", CATEGORY_ACOUSTIC, "Jumbo", "Caja jumbo al estilo de una Gibson J-200: graves profundos y sonido amplio para rasgueo.") {
                copy(instrument = TrackEffects.GUITAR_JUMBO, compressor = true, compressorAmount = 0.3f)
            },
            style("hombro", CATEGORY_ACOUSTIC, "Hombro redondo", "Al estilo de una Gibson J-45 o J-160E: medios al frente, menos retumbe y un ataque seco que se acomoda bien en la mezcla.") {
                copy(instrument = TrackEffects.GUITAR_ROUND_SHOULDER, compressor = true, compressorAmount = 0.35f)
            },
            style("auditorio", CATEGORY_ACOUSTIC, "Auditorio moderno", "Al estilo de una Taylor de cuerpo auditorio: definición, agudos claros y graves controlados.") {
                copy(instrument = TrackEffects.GUITAR_AUDITORIUM, compressor = true, compressorAmount = 0.3f)
            },
            style("doce_ac", CATEGORY_ACOUSTIC, "Doce cuerdas", "Acústica de doce cuerdas: a cada nota se suma su octava con una ligera separación estéreo.") {
                copy(instrument = TrackEffects.GUITAR_TWELVE_ACOUSTIC, compressor = true, compressorAmount = 0.35f)
            },
            style("concierto", CATEGORY_ACOUSTIC, "Clásica de concierto", "Sigue siendo nailon, pero con menos retumbe y más aire, como una clásica de concierto bien grabada.") {
                copy(instrument = TrackEffects.GUITAR_CONCERT, compressor = true, compressorAmount = 0.25f)
            },

            style("help_rick", CATEGORY_BEATLES, "Help! · Rickenbacker 12", "Eléctrica de doce cuerdas por un Vox limpio y comprimido, como la Rickenbacker 360/12 de Harrison en Ticket to Ride.") {
                copy(instrument = TrackEffects.GUITAR_RICKENBACKER, compressor = true, compressorAmount = 0.5f).withAmpModel(TrackEffects.AMP_AC30, gain = 0.3f, treble = 0.35f, presence = 0.15f, level = 3f)
            },
            style("help_folk", CATEGORY_BEATLES, "Help! · acústicas folk", "Doce cuerdas acústica con compresión de estudio, en la línea de la Framus Hootenanny de You've Got to Hide Your Love Away.") {
                copy(instrument = TrackEffects.GUITAR_TWELVE_ACOUSTIC, compressor = true, compressorAmount = 0.45f)
            },
            style("rubber_strat", CATEGORY_BEATLES, "Rubber Soul · Stratocaster", "Stratocaster muy aguda y doblada, como las dos Strat al unísono de Nowhere Man.") {
                copy(instrument = TrackEffects.GUITAR_STRAT, compressor = true, compressorAmount = 0.4f,
                    modulation = TrackEffects.MOD_DOUBLE, modRate = 0.3f, modDepth = 0.3f, modMix = 0.7f)
                    .withAmpModel(TrackEffects.AMP_AC30, gain = 0.3f, treble = 0.9f, presence = 0.21f, level = 1.2f)
            },
            style("rubber_acoustic", CATEGORY_BEATLES, "Rubber Soul · acústicas", "Acústica de hombro redondo con la compresión marcada de la época, cercana a la Gibson J-160E de Girl y Norwegian Wood.") {
                copy(instrument = TrackEffects.GUITAR_ROUND_SHOULDER, compressor = true, compressorAmount = 0.55f)
            },
            style("revolver_casino", CATEGORY_BEATLES, "Revolver · Casino saturado", "Epiphone Casino por un Bassman empujado, compresión fuerte y doblaje automático, como en Taxman o And Your Bird Can Sing.") {
                copy(instrument = TrackEffects.GUITAR_CASINO, compressor = true, compressorAmount = 0.6f,
                    modulation = TrackEffects.MOD_DOUBLE, modRate = 0.35f, modDepth = 0.35f, modMix = 0.5f)
                    .withAmpModel(TrackEffects.AMP_BASSMAN, gain = 0.6f, treble = 0.6f, presence = 0.38f, level = 2.4f)
            },
            style("revolver_reverse", CATEGORY_BEATLES, "Revolver · guitarra al revés", "Fuzz y eco invertido que reproduce cada fragmento de atrás hacia delante, en el espíritu del solo de I'm Only Sleeping.") {
                copy(instrument = TrackEffects.GUITAR_CASINO, pedal = TrackEffects.PEDAL_FUZZ, pedalDrive = 0.5f, pedalTone = 0.45f, pedalLevel = 0.5f,
                    delay = TrackEffects.DELAY_REVERSE, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.1f, delayMix = 0.9f)
                    .withAmpModel(TrackEffects.AMP_AC30, gain = 0.3f, treble = 0.59f, presence = 0.15f, level = 0.3f)
            },
            style("pepper_fuzz", CATEGORY_BEATLES, "Sgt. Pepper · fuzz", "Casino con fuzz de transistores y un Vox, el carácter áspero de las guitarras de 1966 y 1967.") {
                copy(instrument = TrackEffects.GUITAR_CASINO, pedal = TrackEffects.PEDAL_FUZZ, pedalDrive = 0.6f, pedalTone = 0.5f, pedalLevel = 0.5f)
                    .withAmpModel(TrackEffects.AMP_AC30, gain = 0.4f, treble = 0.41f, presence = 0.15f, level = 3.3f)
            },
            style("abbey_leslie", CATEGORY_BEATLES, "Abbey Road · Les Paul con Leslie", "Les Paul por un Fender Twin y un altavoz giratorio Leslie, como el solo de Harrison en Something.") {
                copy(instrument = TrackEffects.GUITAR_LES_PAUL, compressor = true, compressorAmount = 0.3f,
                    modulation = TrackEffects.MOD_ROTARY, modRate = 0.05f, modDepth = 0.6f, modMix = 0.85f)
                    .withAmpModel(TrackEffects.AMP_TWIN, gain = 0.4f, treble = 0.6f, presence = 0.23f, level = 6.1f)
            },
            style("abbey_casino", CATEGORY_BEATLES, "Abbey Road · Casino y Twin", "Epiphone Casino por un Fender Twin con algo de empuje, el sonido de Come Together y Oh! Darling.") {
                copy(instrument = TrackEffects.GUITAR_CASINO, compressor = true, compressorAmount = 0.35f).withAmpModel(TrackEffects.AMP_TWIN, gain = 0.5f, treble = 0.55f, presence = 0.15f, level = 1.1f)
            },
            style("abbey_jumbo", CATEGORY_BEATLES, "Abbey Road · acústica jumbo", "Acústica jumbo brillante con compresión, en la línea de la Gibson J-200 que Harrison usaba en 1969.") {
                copy(instrument = TrackEffects.GUITAR_JUMBO, compressor = true, compressorAmount = 0.4f)
            },

            style("scorp_80s", CATEGORY_SCORPIONS, "Hard rock de los 80", "Flying V o Explorer por un Marshall JCM800, la base de The Zoo, Big City Nights y Rock You Like a Hurricane.") {
                copy(instrument = TrackEffects.GUITAR_FLYING_V, delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_EIGHTH, delayFeedback = 0.2f, delayMix = 0.1f)
                    .withAmpModel(TrackEffects.AMP_JCM800, gain = 0.55f, treble = 0.6f, presence = 0.66f, level = 2.2f)
            },
            style("scorp_ballad", CATEGORY_SCORPIONS, "Baladas", "Marshall al borde de la saturación con chorus y eco, como en Still Loving You o Always Somewhere.") {
                copy(instrument = TrackEffects.GUITAR_FLYING_V,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.55f, modDepth = 0.4f, modMix = 0.4f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.3f, delayMix = 0.2f)
                    .withAmpModel(TrackEffects.AMP_JCM800, gain = 0.15f, treble = 0.6f, presence = 0.63f, level = 1.6f).copy(gate = false)
            },
            style("scorp_wind", CATEGORY_SCORPIONS, "Wind of Change", "Stratocaster limpia por un Vox con eco y un chorus discreto.") {
                copy(instrument = TrackEffects.GUITAR_STRAT,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.5f, modDepth = 0.3f, modMix = 0.3f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_EIGHTH_DOTTED, delayFeedback = 0.3f, delayMix = 0.2f)
                    .withAmpModel(TrackEffects.AMP_AC30, gain = 0.2f, treble = 0.35f, presence = 0.15f, level = 3.5f)
            },

            style("met_puppets", CATEGORY_METALLICA, "Master of Puppets", "Flying V con un Tube Screamer de refuerzo hacia un Mesa/Boogie Mark IIC+ con los medios en V y puerta de ruido cerrada.") {
                copy(instrument = TrackEffects.GUITAR_FLYING_V, pedal = TrackEffects.PEDAL_SCREAMER, pedalDrive = 0.1f, pedalTone = 0.5f, pedalLevel = 0.8f)
                    .withAmpModel(TrackEffects.AMP_MARK, gain = 0.65f, bass = 0.3f, mid = 0.3f, treble = 0.55f, presence = 0.27f, level = 2.1f)
            },
            style("met_lightning", CATEGORY_METALLICA, "Ride the Lightning", "Marshall JCM800 al máximo empujado por un Tube Screamer, el sonido de los dos primeros discos.") {
                copy(instrument = TrackEffects.GUITAR_FLYING_V, pedal = TrackEffects.PEDAL_SCREAMER, pedalDrive = 0.3f, pedalTone = 0.55f, pedalLevel = 0.8f)
                    .withAmpModel(TrackEffects.AMP_JCM800, gain = 0.85f, treble = 0.6f, presence = 0.8f, level = 1.3f)
            },
            style("met_clean", CATEGORY_METALLICA, "Limpios", "Roland JC-120 con chorus, el amplificador limpio que Hetfield usa desde Master of Puppets.") {
                copy(instrument = TrackEffects.GUITAR_FLYING_V,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.55f, modDepth = 0.45f, modMix = 0.5f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.25f, delayMix = 0.15f)
                    .withAmpModel(TrackEffects.AMP_JC120, treble = 0.72f, presence = 0.9f, level = -1.3f)
            },

            style("pantera_cfh", CATEGORY_PANTERA, "Cowboys from Hell", "Dean ML con pastilla de alta salida, ecualizador de seis bandas como refuerzo y Randall de transistores con medios recortados, puerta de ruido muy cerrada y un flanger sutil.") {
                copy(instrument = TrackEffects.GUITAR_DEAN_ML, pedal = TrackEffects.PEDAL_SIX_BAND, pedalDrive = 0.7f, pedalTone = 0.6f, pedalLevel = 0.8f,
                    modulation = TrackEffects.MOD_FLANGER, modRate = 0.2f, modDepth = 0.3f, modMix = 0.2f)
                    .withAmpModel(TrackEffects.AMP_RANDALL, gain = 0.85f, bass = 0.7f, mid = 0.3f, treble = 0.75f, presence = 0.33f, level = 4.9f)
                    .copy(gateDb = -52f)
            },
            style("pantera_lead", CATEGORY_PANTERA, "Solos", "La misma base con algo menos de ganancia y eco para los solos.") {
                copy(instrument = TrackEffects.GUITAR_DEAN_ML, pedal = TrackEffects.PEDAL_SIX_BAND, pedalDrive = 0.6f, pedalTone = 0.6f, pedalLevel = 0.75f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_EIGHTH_DOTTED, delayFeedback = 0.3f, delayMix = 0.18f)
                    .withAmpModel(TrackEffects.AMP_RANDALL, gain = 0.8f, bass = 0.6f, mid = 0.45f, treble = 0.7f, presence = 0.48f, level = 3f)
            },

            bassStyle("b_hofner", CATEGORY_BEATLES, "Höfner de violín", "Bajo Höfner 500/1 con cuerdas lisas: sonido redondo, hueco y de notas cortas, el de los primeros discos y de Rubber Soul.") {
                copy(bassModel = TrackEffects.BASS_HOFNER, bassSub = 0.3f, bassAttack = 0.2f, compressor = true, compressorAmount = 0.4f,
                    bassAmp = TrackEffects.BASS_AMP_TUBE, bassAmpDrive = 0.2f)
            },
            bassStyle("b_rick", CATEGORY_BEATLES, "Rickenbacker · Revolver", "Rickenbacker 4001S con más sustain y medios marcados, comprimido como en Rain, Paperback Writer o Taxman.") {
                copy(bassModel = TrackEffects.BASS_RICKENBACKER, bassSub = 0.35f, bassAttack = 0.4f, compressor = true, compressorAmount = 0.5f,
                    bassAmp = TrackEffects.BASS_AMP_TUBE, bassAmpDrive = 0.3f, bassMid = 0.6f, bassHigh = 0.6f)
            },
            bassStyle("b_bulldog", CATEGORY_BEATLES, "Rickenbacker · Hey Bulldog", "La Rickenbacker más empujada y al frente, con un amplificador saturado ligeramente.") {
                copy(bassModel = TrackEffects.BASS_RICKENBACKER, bassSub = 0.35f, bassAttack = 0.5f, compressor = true, compressorAmount = 0.5f,
                    bassAmp = TrackEffects.BASS_AMP_SVT, bassAmpDrive = 0.45f, bassHigh = 0.65f)
            },
            bassStyle("b_think", CATEGORY_BEATLES, "Bajo con fuzz", "Fuzz de transistores mezclado con el bajo limpio, como la línea con fuzz de Think for Yourself.") {
                copy(bassModel = TrackEffects.BASS_RICKENBACKER, bassSub = 0.4f, bassAttack = 0.4f,
                    bassPedal = TrackEffects.BASS_PEDAL_FUZZ, bassPedalDrive = 0.7f, bassPedalBlend = 0.5f,
                    bassAmp = TrackEffects.BASS_AMP_TUBE, bassAmpDrive = 0.2f)
            },
            bassStyle("b_jazz", CATEGORY_BEATLES, "Fender Jazz · White Album", "Fender Jazz Bass con púa y cuerdas lisas, el sonido con chasquido del álbum blanco.") {
                copy(bassModel = TrackEffects.BASS_JAZZ, bassSub = 0.35f, bassAttack = 0.6f, compressor = true, compressorAmount = 0.45f,
                    bassAmp = TrackEffects.BASS_AMP_TUBE, bassAmpDrive = 0.25f)
            },
            bassStyle("b_six", CATEGORY_BEATLES, "Fender Bass VI", "Bajo de seis cuerdas, más agudo y con más ataque, el que tocaban Lennon y Harrison en algunas canciones del álbum blanco.") {
                copy(bassModel = TrackEffects.BASS_SIX, bassSub = 0.25f, bassAttack = 0.5f, bassAmp = TrackEffects.BASS_AMP_SVT, bassAmpDrive = 0.5f)
            },
            bassStyle("b_abbey", CATEGORY_BEATLES, "Rickenbacker · Abbey Road", "Rickenbacker con graves gruesos y compresión, en la línea de Come Together y I Want You.") {
                copy(bassModel = TrackEffects.BASS_RICKENBACKER, bassSub = 0.5f, bassAttack = 0.35f, compressor = true, compressorAmount = 0.45f,
                    bassAmp = TrackEffects.BASS_AMP_TUBE, bassAmpDrive = 0.3f, bassLow = 0.6f)
            },
            bassStyle("b_cliff", CATEGORY_HARD_ROCK, "Cliff Burton", "Rickenbacker 4001 con Big Muff y compresor, el bajo saturado de los primeros discos de Metallica.") {
                copy(bassModel = TrackEffects.BASS_RICKENBACKER, bassSub = 0.4f, bassAttack = 0.4f, compressor = true, compressorAmount = 0.5f,
                    bassPedal = TrackEffects.BASS_PEDAL_MUFF, bassPedalDrive = 0.6f, bassPedalBlend = 0.7f,
                    bassAmp = TrackEffects.BASS_AMP_SVT, bassAmpDrive = 0.3f)
            },
            bassStyle("b_metal", CATEGORY_HARD_ROCK, "Metal con púa", "Bajo activo tocado con púa, medios recortados y amplificador con grano, como en el metal de los 90.") {
                copy(bassModel = TrackEffects.BASS_ACTIVE, bassSub = 0.4f, bassAttack = 0.7f, compressor = true, compressorAmount = 0.5f, gate = true, gateDb = -58f,
                    bassAmp = TrackEffects.BASS_AMP_SVT, bassAmpDrive = 0.55f, bassMid = 0.35f, bassHigh = 0.65f)
            },
            bassStyle("b_rock80", CATEGORY_HARD_ROCK, "Hard rock de los 80", "Precision con púa por un amplificador de válvulas grande, firme debajo de las guitarras.") {
                copy(bassModel = TrackEffects.BASS_PRECISION, bassSub = 0.4f, bassAttack = 0.5f, compressor = true, compressorAmount = 0.45f,
                    bassAmp = TrackEffects.BASS_AMP_SVT, bassAmpDrive = 0.35f)
            },
            bassStyle("b_motown", CATEGORY_GENRES, "Soul y Motown", "Precision con cuerdas lisas y amplificador de válvulas limpio: grave cálido y sin agudos.") {
                copy(bassModel = TrackEffects.BASS_PRECISION, bassSub = 0.4f, bassAttack = 0.2f, compressor = true, compressorAmount = 0.35f,
                    bassAmp = TrackEffects.BASS_AMP_TUBE, bassAmpDrive = 0.2f, bassHigh = 0.35f)
            },
            bassStyle("b_upright", CATEGORY_GENRES, "Contrabajo de jazz", "Contrabajo acústico de madera, con golpe al inicio y notas que se apagan pronto.") {
                copy(bassModel = TrackEffects.BASS_UPRIGHT, bassSub = 0.3f, bassAttack = 0.2f)
            },
            bassStyle("b_acoustic", CATEGORY_GENRES, "Bajo acústico", "Bajo de caja para sesiones acústicas y unplugged.") {
                copy(bassModel = TrackEffects.BASS_ACOUSTIC, bassSub = 0.3f, bassAttack = 0.3f, compressor = true, compressorAmount = 0.3f)
            },
            bassStyle("b_sub", CATEGORY_GENRES, "Grave profundo", "Mucho refuerzo de la fundamental y pocos agudos, para pop moderno, reggae o baladas.") {
                copy(bassModel = TrackEffects.BASS_PRECISION, bassSub = 0.9f, bassAttack = 0.1f, compressor = true, compressorAmount = 0.4f, bassHigh = 0.3f)
            },
            style("balada", CATEGORY_GENRES, "Balada pop", "Compresión suave, chorus discreto y un eco a tiempo en corchea con puntillo.") {
                copy(compressor = true, compressorAmount = 0.35f,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.55f, modDepth = 0.35f, modMix = 0.35f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_EIGHTH_DOTTED, delayFeedback = 0.25f, delayMix = 0.18f)
            },
            style("bossa", CATEGORY_GENRES, "Bossa y jazz", "Nailon de concierto con compresión ligera y una saturación de cinta muy leve.") {
                copy(instrument = TrackEffects.GUITAR_CONCERT, compressor = true, compressorAmount = 0.3f).withAmpModel(TrackEffects.AMP_TAPE, gain = 0.25f, treble = 0.4f, presence = 0.59f, level = -0.6f)
            },
            style("ochentas", CATEGORY_GENRES, "Ochentas", "Ensamble de chorus brillante y eco a negras.") {
                copy(instrument = TrackEffects.GUITAR_AUDITORIUM, compressor = true, compressorAmount = 0.4f,
                    modulation = TrackEffects.MOD_ENSEMBLE, modRate = 0.55f, modDepth = 0.5f, modMix = 0.6f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.35f, delayMix = 0.25f)
            },
            style("ambiental", CATEGORY_GENRES, "Ambiental", "Ecos de cinta largos y un chorus lento. Combínalo con la reverberación Sala.") {
                copy(modulation = TrackEffects.MOD_CHORUS, modRate = 0.4f, modDepth = 0.3f, modMix = 0.3f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.55f, delayMix = 0.35f)
            },
            style("lofi", CATEGORY_GENRES, "Lo-fi", "Cinta saturada, agudos apagados y un eco corto.") {
                copy(delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_FREE, delayMs = 110f, delayFeedback = 0.1f, delayMix = 0.2f)
                    .withAmpModel(TrackEffects.AMP_TAPE, gain = 0.7f, treble = 0.2f, presence = 0.36f, level = 0.6f)
            },
            style("western", CATEGORY_GENRES, "Trémolo western", "Fender Twin limpio con trémolo y eco corto de cinta.") {
                copy(instrument = TrackEffects.GUITAR_TELE,
                    modulation = TrackEffects.MOD_TREMOLO, modRate = 0.6f, modDepth = 0.6f, modMix = 1f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_EIGHTH, delayFeedback = 0.2f, delayMix = 0.2f)
                    .withAmpModel(TrackEffects.AMP_TWIN, gain = 0.3f, treble = 0.4f, presence = 0.15f, level = 6.2f)
            },
            style("psicodelico", CATEGORY_GENRES, "Psicodélico", "Phaser lento con ecos de cinta.") {
                copy(modulation = TrackEffects.MOD_PHASER, modRate = 0.4f, modDepth = 0.6f, modMix = 0.7f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_EIGHTH_DOTTED, delayFeedback = 0.4f, delayMix = 0.25f)
            },

            voiceStyle("v_concierto", CATEGORY_KEYS, "Piano de concierto", "Piano de cola limpio, con toda la dinámica de tu toque. Súmale la reverberación Sala del proyecto.") {
                copy(voice = TrackEffects.VOICE_GRAND_PIANO, voiceDynamics = 0.6f)
            },
            voiceStyle("v_balada", CATEGORY_KEYS, "Balada al piano", "Piano brillante con la dinámica más pareja y un eco discreto, como en el pop de los 80 y 90.") {
                copy(voice = TrackEffects.VOICE_BRIGHT_PIANO, voiceDynamics = 0.4f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.2f, delayMix = 0.12f)
            },
            voiceStyle("v_rhodes", CATEGORY_KEYS, "Rhodes setentero", "Piano eléctrico con un trémolo suave, el de las baladas de soul y jazz de los 70.") {
                copy(voice = TrackEffects.VOICE_RHODES, voiceDynamics = 0.6f,
                    modulation = TrackEffects.MOD_TREMOLO, modRate = 0.45f, modDepth = 0.3f, modMix = 1f)
            },
            voiceStyle("v_hammond", CATEGORY_KEYS, "Hammond con Leslie", "Órgano de ruedas fónicas por un altavoz giratorio lento, como en el rock y el gospel de los 60.") {
                copy(voice = TrackEffects.VOICE_PERC_ORGAN, modulation = TrackEffects.MOD_ROTARY, modRate = 0.05f, modDepth = 0.6f, modMix = 1f)
            },
            voiceStyle("v_leslie_rapido", CATEGORY_KEYS, "Órgano de rock", "Hammond saturado con el Leslie en velocidad rápida, para riffs y solos.") {
                copy(voice = TrackEffects.VOICE_ROCK_ORGAN, modulation = TrackEffects.MOD_ROTARY, modRate = 0.9f, modDepth = 0.7f, modMix = 1f)
            },
            voiceStyle("v_iglesia", CATEGORY_KEYS, "Órgano de iglesia", "Órgano de tubos con una cola de eco larga, como en un templo.") {
                copy(voice = TrackEffects.VOICE_PIPE_ORGAN,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.35f, delayMix = 0.18f)
            },
            voiceStyle("v_vibra", CATEGORY_KEYS, "Vibráfono de jazz", "Vibráfono con un poco de chorus, para arpegios y acordes de jazz.") {
                copy(voice = TrackEffects.VOICE_VIBRAPHONE, voiceDynamics = 0.6f,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.4f, modDepth = 0.25f, modMix = 0.25f)
            },
            voiceStyle("v_cuerdas", CATEGORY_ORCHESTRA, "Cuerdas de película", "Sección de cuerdas lenta y un eco largo y suave detrás.") {
                copy(voice = TrackEffects.VOICE_SLOW_STRINGS, voiceDynamics = 0.4f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.3f, delayMix = 0.15f)
            },
            voiceStyle("v_violin", CATEGORY_ORCHESTRA, "Violín solista", "Violín al frente que sigue la melodía más aguda de lo que tocas.") {
                copy(voice = TrackEffects.VOICE_VIOLIN, voiceDynamics = 0.5f)
            },
            voiceStyle("v_arpa", CATEGORY_ORCHESTRA, "Arpa", "Arpa de concierto; los arpegios de guitarra se convierten de forma muy natural.") {
                copy(voice = TrackEffects.VOICE_HARP, voiceDynamics = 0.6f)
            },
            voiceStyle("v_mariachi", CATEGORY_ORCHESTRA, "Trompeta mariachi", "Trompeta brillante con un eco corto de sala, al frente como en el mariachi.") {
                copy(voice = TrackEffects.VOICE_TRUMPET, voiceDynamics = 0.6f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_FREE, delayMs = 90f, delayFeedback = 0.1f, delayMix = 0.12f)
            },
            voiceStyle("v_jazz_trompeta", CATEGORY_ORCHESTRA, "Trompeta con sordina", "Trompeta con sordina harmon, íntima y cercana, como en el jazz modal.") {
                copy(voice = TrackEffects.VOICE_MUTED_TRUMPET, voiceDynamics = 0.5f)
            },
            voiceStyle("v_metales", CATEGORY_ORCHESTRA, "Sección de metales", "Acordes de metales con empuje, para funk, soul y salsa.") {
                copy(voice = TrackEffects.VOICE_BRASS, voiceDynamics = 0.6f)
            },
            voiceStyle("v_sax", CATEGORY_ORCHESTRA, "Sax de balada", "Saxofón tenor con un eco a negras, el solo de las baladas de los 80.") {
                copy(voice = TrackEffects.VOICE_TENOR_SAX, voiceDynamics = 0.5f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.25f, delayMix = 0.15f)
            },
            voiceStyle("v_flauta", CATEGORY_ORCHESTRA, "Flauta", "Flauta traversa una octava arriba, ligera y con aire.") {
                copy(voice = TrackEffects.VOICE_FLUTE, voiceDynamics = 0.5f)
            },
            voiceStyle("v_andina", CATEGORY_ORCHESTRA, "Flauta andina", "Flauta de pan con un eco de cinta corto, al estilo de la música andina.") {
                copy(voice = TrackEffects.VOICE_PAN_FLUTE, voiceDynamics = 0.5f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_EIGHTH, delayFeedback = 0.2f, delayMix = 0.15f)
            },
            voiceStyle("v_acero", CATEGORY_GUITAR_BASS, "Acústica de acero", "Tus acordes tocados por una acústica de acero, con un chorus muy leve para abrirla.") {
                copy(voice = TrackEffects.VOICE_STEEL_GUITAR, voiceDynamics = 0.6f,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.4f, modDepth = 0.2f, modMix = 0.2f)
            },
            voiceStyle("v_jazz_guitar", CATEGORY_GUITAR_BASS, "Guitarra de jazz", "Eléctrica de caja cálida con un eco corto, para acordes y melodías de jazz.") {
                copy(voice = TrackEffects.VOICE_JAZZ_GUITAR, voiceDynamics = 0.6f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_FREE, delayMs = 120f, delayFeedback = 0.1f, delayMix = 0.12f)
            },
            voiceStyle("v_ukulele", CATEGORY_GUITAR_BASS, "Ukulele", "Ukulele brillante; los rasgueos y arpegios suenan en su registro agudo.") {
                copy(voice = TrackEffects.VOICE_UKULELE, voiceDynamics = 0.6f)
            },
            voiceStyle("v_mandolina", CATEGORY_GUITAR_BASS, "Mandolina", "Mandolina con cuerdas dobles, para melodías folk y música de cuerdas.") {
                copy(voice = TrackEffects.VOICE_MANDOLIN, voiceDynamics = 0.6f)
            },
            voiceStyle("v_sitar", CATEGORY_GUITAR_BASS, "Sitar psicodélico", "Sitar con un eco de cinta, el sonido de la India en el rock de los 60.") {
                copy(voice = TrackEffects.VOICE_SITAR, voiceDynamics = 0.5f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_EIGHTH, delayFeedback = 0.25f, delayMix = 0.15f)
            },
            voiceStyle("v_bajo_dedos", CATEGORY_GUITAR_BASS, "Bajo de acompañamiento", "Bajo con dedos de sonido cálido y redondo, para acompañar baladas y canciones tranquilas.") {
                copy(voice = TrackEffects.VOICE_FINGER_BASS, voiceDynamics = 0.4f)
            },
            voiceStyle("v_bajo_rock", CATEGORY_GUITAR_BASS, "Bajo de rock", "Bajo con púa firme y parejo, para rock y pop.") {
                copy(voice = TrackEffects.VOICE_PICK_BASS, voiceDynamics = 0.3f)
            },
            voiceStyle("v_fretless", CATEGORY_GUITAR_BASS, "Fretless de jazz", "Bajo sin trastes con un chorus sutil, al estilo del jazz fusión de los 80.") {
                copy(voice = TrackEffects.VOICE_FRETLESS_BASS, voiceDynamics = 0.5f,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.35f, modDepth = 0.25f, modMix = 0.25f)
            },
            voiceStyle("v_slap", CATEGORY_GUITAR_BASS, "Bajo slap", "Bajo con slap para funk; responde mejor a notas cortas y marcadas.") {
                copy(voice = TrackEffects.VOICE_SLAP_BASS, voiceDynamics = 0.6f)
            },
            voiceStyle("v_synth_bass", CATEGORY_GUITAR_BASS, "Bajo sintético", "Bajo de sintetizador analógico, parejo y profundo, para pop y electrónica.") {
                copy(voice = TrackEffects.VOICE_SYNTH_BASS, voiceDynamics = 0.2f)
            },
            vocalStyle("vz_natural", "Voz natural afinada", "Corrige la afinación con suavidad y conserva tu vibrato y tus deslizamientos. Voz clara, sin eses ásperas y con el volumen parejo.") {
                copy(vocalTune = true, vocalAmount = 0.6f, vocalSpeed = 90f, vocalClarity = 0.55f, vocalBody = 0.5f, vocalDeess = 0.4f, vocalComp = 0.45f)
            },
            vocalStyle("vz_pop", "Pop moderno", "Afinación firme y rápida, mucha presencia, compresión marcada y un doblaje sutil, como en las producciones actuales.") {
                copy(vocalTune = true, vocalAmount = 0.9f, vocalSpeed = 25f, vocalClarity = 0.75f, vocalBody = 0.4f, vocalDeess = 0.55f, vocalComp = 0.7f,
                    modulation = TrackEffects.MOD_DOUBLE, modRate = 0.3f, modDepth = 0.3f, modMix = 0.3f)
            },
            vocalStyle("vz_robot", "Efecto autotune", "Corrección instantánea: la voz salta de nota en nota sin transiciones, el efecto que popularizaron Cher y T-Pain.") {
                copy(vocalTune = true, vocalAmount = 1f, vocalSpeed = 0f, vocalClarity = 0.65f, vocalBody = 0.45f, vocalDeess = 0.45f, vocalComp = 0.6f)
            },
            vocalStyle("vz_balada", "Balada con eco", "Afinación natural, voz cálida y un eco suave a negras que la acompaña.") {
                copy(vocalTune = true, vocalAmount = 0.7f, vocalSpeed = 60f, vocalClarity = 0.5f, vocalBody = 0.6f, vocalDeess = 0.4f, vocalComp = 0.5f,
                    delay = TrackEffects.DELAY_DIGITAL, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.25f, delayMix = 0.15f)
            },
            vocalStyle("vz_sesenta", "Voz de los 60", "Sin afinación automática, con eco de cinta corto y compresión de válvulas, como en los discos de los Beatles.") {
                copy(vocalTune = false, vocalClarity = 0.45f, vocalBody = 0.55f, vocalDeess = 0.3f, vocalComp = 0.65f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_FREE, delayMs = 110f, delayFeedback = 0.15f, delayMix = 0.2f)
            },
            vocalStyle("vz_limpia", "Solo limpieza", "Sin afinar: solo ecualización de voz, control de eses y compresión para que se escuche clara y al frente.") {
                copy(vocalTune = false, vocalClarity = 0.6f, vocalBody = 0.45f, vocalDeess = 0.5f, vocalComp = 0.5f)
            },
            voiceStyle("v_pad", CATEGORY_SYNTH, "Pad ambiental", "Colchón de sintetizador lento con ecos de cinta largos.") {
                copy(voice = TrackEffects.VOICE_WARM_PAD, voiceDynamics = 0.3f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_EIGHTH_DOTTED, delayFeedback = 0.45f, delayMix = 0.25f)
            },
            voiceStyle("v_coro", CATEGORY_SYNTH, "Coro celestial", "Coro con ensamble de chorus y eco largo, para fondos y finales.") {
                copy(voice = TrackEffects.VOICE_CHOIR, voiceDynamics = 0.3f,
                    modulation = TrackEffects.MOD_ENSEMBLE, modRate = 0.4f, modDepth = 0.35f, modMix = 0.35f,
                    delay = TrackEffects.DELAY_TAPE, delaySync = TrackEffects.SYNC_QUARTER, delayFeedback = 0.35f, delayMix = 0.18f)
            },
            voiceStyle("v_ochentas", CATEGORY_SYNTH, "Lead de los 80", "Sintetizador de onda cuadrada con eco ping-pong, para melodías.") {
                copy(voice = TrackEffects.VOICE_SQUARE_LEAD, voiceDynamics = 0.3f,
                    delay = TrackEffects.DELAY_PING_PONG, delaySync = TrackEffects.SYNC_EIGHTH_DOTTED, delayFeedback = 0.35f, delayMix = 0.22f)
            },
            voiceStyle("v_polisinte", CATEGORY_SYNTH, "Sintetizador polifónico", "Acordes de sintetizador con chorus ancho, como en el pop de los 80.") {
                copy(voice = TrackEffects.VOICE_POLYSYNTH, voiceDynamics = 0.4f,
                    modulation = TrackEffects.MOD_CHORUS, modRate = 0.5f, modDepth = 0.4f, modMix = 0.4f)
            }
        )

        fun find(id: String): EffectStyle? = all.firstOrNull { it.id == id }
    }
}
