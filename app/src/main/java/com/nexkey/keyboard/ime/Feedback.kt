package com.nexkey.keyboard.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Звуки синтезируются на устройстве, поэтому в APK нет чужих аудиофайлов. */
class Feedback(private val context: Context) {
    private var pool: SoundPool? = null
    private var pack = ""
    private val ids = IntArray(4)

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun key(kind: KeyKind, prefs: Prefs) {
        sound(kind, prefs)
        vibrate(prefs)
    }

    fun sound(kind: KeyKind, prefs: Prefs) {
        val name = prefs[S.sound]
        if (name == "none") return
        if (name != pack) load(name)
        val slot = if (!prefs[S.soundSpecial]) 0 else when (kind) {
            KeyKind.SPACE -> 1
            KeyKind.ENTER -> 2
            KeyKind.DELETE -> 3
            else -> 0
        }
        val v = prefs[S.volume] / 100f
        val rate = if (prefs[S.soundPitch]) .94f + Random.nextFloat() * .12f else 1f
        pool?.play(ids[slot], v, v, 1, 0, rate)
    }

    fun vibrate(prefs: Prefs) {
        val v = vibrator ?: return
        val (ms, amp) = when (prefs[S.vibration]) {
            "light" -> 12L to 60
            "medium" -> 20L to 130
            "strong" -> 32L to 255
            "custom" -> prefs[S.vibMs].toLong() to prefs[S.vibAmp]
            else -> return
        }
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(ms, if (v.hasAmplitudeControl()) amp else VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        pool?.release()
        pool = null
        pack = ""
    }

    private fun load(name: String) {
        release()
        pack = name
        val p = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        val dir = File(context.cacheDir, "sounds1").apply { mkdirs() }
        floatArrayOf(1f, .65f, 1.3f, .82f).forEachIndexed { i, tune ->
            val file = File(dir, "${name}_$i.wav")
            runCatching {
                if (!file.exists()) file.writeBytes(wav(synth(name, tune, if (i == 2) 1.8f else 1f)))
                ids[i] = p.load(file.path, 1)
            }
        }
        pool = p
    }

    private fun synth(name: String, tune: Float, length: Float): ShortArray {
        val ms = when (name) { "glass" -> 90; "water" -> 85; "game" -> 70; "type" -> 55; "minimal" -> 18; else -> 45 }
        val n = (RATE * ms * length / 1000).toInt()
        val noise = Random(name.hashCode())
        var phase = 0.0
        var low = 0f
        return ShortArray(n) { i ->
            val t = i.toFloat() / RATE
            val k = i.toFloat() / n
            fun tone(freq: Float): Float {
                phase += 2 * PI * freq * tune / RATE
                return sin(phase).toFloat()
            }
            val raw = noise.nextFloat() * 2 - 1
            low += (raw - low) * .35f
            val v = when (name) {
                "mech" -> low * exp(-t * 260) + .5f * tone(1900f) * exp(-t * 130)
                "soft" -> tone(240f) * exp(-t * 90) * .8f
                "glass" -> (.6f * sin(2 * PI.toFloat() * 2350f * tune * t) + .4f * sin(2 * PI.toFloat() * 3520f * tune * t)) * exp(-t * 55)
                "type" -> raw * exp(-t * 500) + .35f * tone(3100f) * exp(-t * 70)
                "electro" -> sign(tone(900f - 500f * k)) * .35f * (1 - k)
                "game" -> sign(tone(if (k < .33f) 520f else if (k < .66f) 660f else 880f)) * .3f * (1 - k)
                "water" -> tone(450f + 1100f * k * k) * sin(PI.toFloat() * k) * .8f
                else -> tone(1100f) * exp(-t * 330)
            }
            // Короткое нарастание и затухание без щелчков.
            val edge = minOf(1f, i / 40f, (n - i) / 80f)
            (v * edge * 22000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun wav(data: ShortArray): ByteArray {
        val b = ByteBuffer.allocate(44 + data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data.size * 2).put("WAVEfmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(data.size * 2)
        data.forEach { b.putShort(it) }
        return b.array()
    }

    private companion object {
        const val RATE = 22050
    }
}
