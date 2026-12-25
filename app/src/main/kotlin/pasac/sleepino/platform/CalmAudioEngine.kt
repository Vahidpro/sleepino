package pasac.sleepino.platform

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

internal enum class BreathSoundKind { INHALE, HOLD, EXHALE }

/**
 * Lightweight offline PCM synthesizer for calm breathing airflow, singing-bowl chimes,
 * and optional gentle breeze ambience — zero external audio assets or permissions required.
 */
internal class CalmAudioEngine(private val scope: CoroutineScope) {
 private var breathJob: Job? = null
 private var ambientJob: Job? = null
 @Volatile private var released = false

 fun playBreathPhase(kind: BreathSoundKind, durationSec: Int) {
  if (released || durationSec <= 0) return
  breathJob?.cancel()
  breathJob = scope.launch(Dispatchers.Default) {
   val totalSamples = (SAMPLE_RATE * durationSec).coerceAtLeast(SAMPLE_RATE / 2)
   val pcm = ShortArray(totalSamples)
   val rng = Random(System.nanoTime())

   // State-variable bandpass filter state for organic airflow breath
   var lp = 0.0
   var bp = 0.0
   val q = when (kind) {
    BreathSoundKind.INHALE -> 0.52
    BreathSoundKind.EXHALE -> 0.62
    BreathSoundKind.HOLD -> 0.60
   }

   val chimeFreq = when (kind) {
    BreathSoundKind.INHALE -> 396.0
    BreathSoundKind.HOLD -> 432.0
    BreathSoundKind.EXHALE -> 330.0
   }
   val chimeDecay = when (kind) {
    BreathSoundKind.HOLD -> 2.6
    else -> 3.0
   }

   for (i in 0 until totalSamples) {
    val t = i.toDouble() / SAMPLE_RATE
    val frac = i.toDouble() / totalSamples.toDouble()

    // 1. Soft singing-bowl chime at phase boundary (gentle attack + warm decay)
    val chimeAttack = (t / 0.035).coerceIn(0.0, 1.0)
    val chimeEnv = chimeAttack * exp(-t * chimeDecay)
    val bowl = (
     sin(2.0 * PI * chimeFreq * t) * 0.72 +
      sin(2.0 * PI * chimeFreq * 2.002 * t) * 0.20 +
      sin(2.0 * PI * chimeFreq * 2.756 * t) * 0.08
     ) * chimeEnv * 0.16

    // 2. Organic filtered breath airflow during inhale & exhale
    var air = 0.0
    if (kind != BreathSoundKind.HOLD) {
     val white = rng.nextDouble() * 2.0 - 1.0
     val cutoffHz = if (kind == BreathSoundKind.INHALE) {
      260.0 + 250.0 * sin(frac * PI * 0.85)
     } else {
      430.0 - 235.0 * frac
     }
     val f = (2.0 * sin(PI * cutoffHz / SAMPLE_RATE)).coerceIn(0.01, 0.75)
     val hp = white - lp - q * bp
     bp += f * hp
     lp += f * bp

     // Smooth raised-cosine breath envelope (zero clicks at boundaries)
     val breathEnv = sin(frac * PI).let { it * it }
     val gain = if (kind == BreathSoundKind.INHALE) 0.28 else 0.34
     air = bp * breathEnv * gain
    }

    val mixed = (bowl + air).coerceIn(-0.92, 0.92)
    pcm[i] = (mixed * Short.MAX_VALUE).toInt().toShort()
   }
   playBuffer(pcm)
  }
 }

 fun playBowlChime(freqHz: Double = 432.0, durationMs: Int = 2000) {
  if (released) return
  scope.launch(Dispatchers.Default) {
   val totalSamples = (SAMPLE_RATE * durationMs) / 1000
   val pcm = ShortArray(totalSamples)
   for (i in 0 until totalSamples) {
    val t = i.toDouble() / SAMPLE_RATE
    val attack = (t / 0.04).coerceIn(0.0, 1.0)
    val decay = exp(-t * 2.0)
    val tailFade = if (i > totalSamples - 1200) (totalSamples - i) / 1200.0 else 1.0
    val wave = (
     sin(2.0 * PI * freqHz * t) * 0.70 +
      sin(2.0 * PI * freqHz * 2.003 * t) * 0.22 +
      sin(2.0 * PI * freqHz * 2.756 * t) * 0.08
     ) * attack * decay * tailFade * 0.26
    pcm[i] = (wave.coerceIn(-0.92, 0.92) * Short.MAX_VALUE).toInt().toShort()
   }
   playBuffer(pcm)
  }
 }

 fun setSoftBreeze(enabled: Boolean) {
  if (released) return
  if (!enabled) {
   ambientJob?.cancel()
   ambientJob = null
   return
  }
  if (ambientJob?.isActive == true) return
  ambientJob = scope.launch(Dispatchers.Default) {
   val minBuf = AudioTrack.getMinBufferSize(
    SAMPLE_RATE,
    AudioFormat.CHANNEL_OUT_MONO,
    AudioFormat.ENCODING_PCM_16BIT
   ).coerceAtLeast(SAMPLE_RATE / 4)
   val track = createTrack(minBuf * 2) ?: return@launch
   val chunk = ShortArray(minBuf / 2)
   val rng = Random(System.nanoTime())
   var brown = 0.0
   var smooth = 0.0
   var sampleIndex = 0L
   try {
    track.play()
    while (isActive && !released) {
     for (i in chunk.indices) {
      val t = sampleIndex.toDouble() / SAMPLE_RATE
      val fadeIn = (t / 1.5).coerceIn(0.0, 1.0)
      val white = rng.nextDouble() * 2.0 - 1.0
      brown = (brown + 0.035 * white).coerceIn(-1.0, 1.0) * 0.996
      smooth += (brown - smooth) * 0.09
      val swell = 0.65 + 0.35 * (0.5 - 0.5 * cos(2.0 * PI * t / 7.5))
      val out = (smooth * swell * fadeIn * 0.28).coerceIn(-0.85, 0.85)
      chunk[i] = (out * Short.MAX_VALUE).toInt().toShort()
      sampleIndex++
     }
     track.write(chunk, 0, chunk.size)
    }
   } catch (_: Throwable) {
    // Ignore audio hardware interruptions gracefully
   } finally {
    runCatching { track.pause(); track.flush(); track.stop(); track.release() }
   }
  }
 }

 fun stopBreath() {
  breathJob?.cancel()
  breathJob = null
 }

 fun release() {
  released = true
  breathJob?.cancel()
  ambientJob?.cancel()
  breathJob = null
  ambientJob = null
 }

 private suspend fun playBuffer(pcm: ShortArray) {
  val minBuf = AudioTrack.getMinBufferSize(
   SAMPLE_RATE,
   AudioFormat.CHANNEL_OUT_MONO,
   AudioFormat.ENCODING_PCM_16BIT
  ).coerceAtLeast(4096)
  val track = createTrack(minBuf * 2) ?: return
  try {
   track.play()
   var offset = 0
   val step = 1200
   while (offset < pcm.size && currentCoroutineContext().isActive && !released) {
    val count = minOf(step, pcm.size - offset)
    val written = track.write(pcm, offset, count)
    if (written <= 0) break
    offset += written
   }
   if (currentCoroutineContext().isActive && !released) {
    delay(80L)
   }
  } catch (_: Throwable) {
   // Ignore audio interruptions
  } finally {
   runCatching { track.pause(); track.flush(); track.stop(); track.release() }
  }
 }

 private fun createTrack(bufferBytes: Int): AudioTrack? = runCatching {
  AudioTrack.Builder()
   .setAudioAttributes(
    AudioAttributes.Builder()
     .setUsage(AudioAttributes.USAGE_MEDIA)
     .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
     .build()
   )
   .setAudioFormat(
    AudioFormat.Builder()
     .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
     .setSampleRate(SAMPLE_RATE)
     .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
     .build()
   )
   .setBufferSizeInBytes(bufferBytes)
   .setTransferMode(AudioTrack.MODE_STREAM)
   .build()
 }.getOrNull()

 companion object {
  private const val SAMPLE_RATE = 24_000
 }
}
