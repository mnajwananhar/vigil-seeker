package com.vigilseeker.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real on-device JNI test verifying VIGIL's bundled offline Sherpa-ONNX 3.3M INT8 wake-word engine
 * actually fires on real spoken "VIGIL" / "Hey VIGIL" 16kHz PCM audio and ignores unrelated speech.
 */
@RunWith(AndroidJUnit4::class)
class VoiceWakeInstrumentedTest {

    private fun readAssetWav(assetName: String): FloatArray {
        val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
        val bytes = testAssets.open(assetName).use { it.readBytes() }
        var pos = 12
        var dataOffset = 44
        var dataSize = bytes.size - 44
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val sz = ByteBuffer.wrap(bytes, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (id == "data") {
                dataOffset = pos + 8
                dataSize = sz.coerceAtMost(bytes.size - dataOffset).coerceAtLeast(0)
                break
            }
            pos += 8 + sz
        }
        val count = dataSize / 2
        val out = FloatArray(count)
        val bb = ByteBuffer.wrap(bytes, dataOffset, count * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            out[i] = bb.short / 32768.0f
        }
        return out
    }

    private fun runKws(spotter: KeywordSpotter, samples: FloatArray): String {
        val stream = spotter.createStream()
        try {
            var offset = 0
            while (offset < samples.size) {
                val end = (offset + 1600).coerceAtMost(samples.size)
                stream.acceptWaveform(samples.copyOfRange(offset, end), 16000)
                while (spotter.isReady(stream)) {
                    spotter.decode(stream)
                }
                val kw = spotter.getResult(stream).keyword.trim()
                if (kw.isNotEmpty()) return kw
                offset = end
            }
            // Trailing silence to flush final word tokens
            stream.acceptWaveform(FloatArray(6400), 16000)
            stream.inputFinished()
            while (spotter.isReady(stream)) {
                spotter.decode(stream)
            }
            return spotter.getResult(stream).keyword.trim()
        } finally {
            stream.release()
        }
    }

    @Test
    fun offlineSherpaOnnxDetectsSpokenVigilAndIgnoresUnrelatedSpeech() {
        val appAssets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "kws/encoder.int8.onnx",
                    decoder = "kws/decoder.onnx",
                    joiner = "kws/joiner.int8.onnx",
                ),
                tokens = "kws/tokens.txt",
                numThreads = 2,
                debug = false,
                provider = "cpu",
                modelType = "",
                modelingUnit = "bpe",
                bpeVocab = "kws/bpe.model",
            ),
            maxActivePaths = 4,
            keywordsFile = "kws/keywords.txt",
            keywordsScore = 1.5f,
            keywordsThreshold = 0.25f,
            numTrailingBlanks = 1,
        )
        val spotter = KeywordSpotter(appAssets, config)
        try {
            val heyVigil = runKws(spotter, readAssetWav("say_hey_vigil.wav"))
            val vigilOnly = runKws(spotter, readAssetWav("say_vigil.wav"))
            val negative = runKws(spotter, readAssetWav("say_negative.wav"))

            android.util.Log.i("VigilKwsTest", "heyVigil='$heyVigil' vigilOnly='$vigilOnly' negative='$negative'")
            assertTrue("Expected 'Hey VIGIL' to trigger KWS, got '$heyVigil'", heyVigil.contains("VIGIL", ignoreCase = true))
            assertTrue("Expected 'VIGIL' to trigger KWS, got '$vigilOnly'", vigilOnly.contains("VIGIL", ignoreCase = true))
            assertTrue("Expected unrelated speech NOT to trigger KWS, got '$negative'", negative.isEmpty())
        } finally {
            spotter.release()
        }
    }
}
