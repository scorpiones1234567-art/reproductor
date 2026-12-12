package com.vinilo.player

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Puente entre el servicio (que analiza el audio) y la pantalla (que dibuja los efectos). */
object SpectrumBus {
    const val BANDS = 24

    private class Frame(val t: Long, val v: FloatArray)

    private val q = java.util.ArrayDeque<Frame>()

    /** Retraso para que lo que se ve coincida con lo que se oye (el audio sale un poco después de analizarse). */
    @Volatile
    var delayMs = 200L

    fun push(v: FloatArray) {
        val now = SystemClock.uptimeMillis()
        synchronized(q) {
            q.addLast(Frame(now, v))
            while (q.size > 80) q.removeFirst()
        }
    }

    fun clear() = synchronized(q) { q.clear() }

    /** Bandas de lo que suena justo ahora, o null si no hay sonido reciente. */
    fun current(): FloatArray? {
        val target = SystemClock.uptimeMillis() - delayMs
        synchronized(q) {
            var best: Frame? = null
            for (f in q) {
                if (f.t <= target) best = f else break
            }
            while (q.size > 1 && (q.peekFirst()?.t ?: target) < target - 1000) q.removeFirst()
            val b = best ?: return null
            return if (target - b.t < 350) b.v else null
        }
    }
}

/** Deja pasar el audio sin cambiarlo y calcula su espectro (FFT) para los efectos. No usa micrófono. */
class SpectrumProcessor : BaseAudioProcessor() {
    private val n = 2048
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val win = FloatArray(n) { (0.5 - 0.5 * cos(2.0 * PI * it / (n - 1))).toFloat() }
    private val acc = FloatArray(n)
    private var fill = 0
    private var sampleRate = 44100
    private var channels = 2
    private var isFloat = false
    private var edges = IntArray(SpectrumBus.BANDS + 1)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET   // formato raro: este procesador se desactiva
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        fill = 0
        val fLo = 40f
        val fHi = minOf(16000f, sampleRate / 2f * 0.9f)
        edges = IntArray(SpectrumBus.BANDS + 1) { b ->
            val f = fLo * (fHi / fLo).pow(b.toFloat() / SpectrumBus.BANDS)
            (f * n / sampleRate).roundToInt().coerceIn(1, n / 2 - 1)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val view = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val bytesPer = if (isFloat) 4 else 2
        val frameBytes = bytesPer * channels
        var pos = view.position()
        val end = view.limit()
        while (pos + frameBytes <= end) {
            var sum = 0f
            for (ch in 0 until channels) {
                sum += if (isFloat) view.getFloat(pos + ch * 4) else view.getShort(pos + ch * 2) / 32768f
            }
            acc[fill++] = sum / channels
            if (fill == n) {
                analyze()
                System.arraycopy(acc, n / 2, acc, 0, n / 2)
                fill = n / 2
            }
            pos += frameBytes
        }
        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onFlush() {
        fill = 0
        SpectrumBus.clear()
    }

    override fun onReset() {
        fill = 0
        SpectrumBus.clear()
    }

    private fun analyze() {
        for (i in 0 until n) {
            re[i] = acc[i] * win[i]
            im[i] = 0f
        }
        fft()
        val bands = FloatArray(SpectrumBus.BANDS)
        for (b in 0 until SpectrumBus.BANDS) {
            val lo = edges[b]
            val hi = maxOf(edges[b + 1], lo + 1)
            var m = 0f
            for (k in lo until hi) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                if (mag > m) m = mag
            }
            val amp = m / (n / 4f)                       // seno a escala completa = 1.0
            var db = 20f * log10(amp + 1e-6f)
            val fc = sampleRate * ((lo + hi) / 2f) / n
            db += 2.5f * log2(maxOf(fc, 50f) / 100f)     // compensa que los agudos suenan más bajos
            val x = ((db + 58f) / 50f).coerceIn(0f, 1f)
            bands[b] = x.pow(1.5f)
        }
        SpectrumBus.push(bands)
    }

    private fun fft() {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = (-2.0 * PI / len).toFloat()
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = i + k + len / 2
                    val tr = re[b] * cr - im[b] * ci
                    val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
