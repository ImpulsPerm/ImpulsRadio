package com.edurda77.impuls.ui.uikit

import android.Manifest
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.edurda77.impuls.ui.theme.blue34
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun SquareBarVisualizerRelease(
    modifier: Modifier = Modifier,
    audioSessionId: Int,
    barCount: Int = 64,
    barColor: Color = Color(0xFF80CBC4),
    peakColor: Color = barColor
) {
    val context = LocalContext.current
    var barHeights by remember { mutableStateOf(FloatArray(barCount) { 0.08f }) }
    var peakHeights by remember { mutableStateOf(FloatArray(barCount) { 0.08f }) }

    DisposableEffect(audioSessionId) {
        barHeights = FloatArray(barCount) { 0.08f }
        peakHeights = FloatArray(barCount) { 0.08f }

        if (audioSessionId <= 0) {
            return@DisposableEffect onDispose { }
        }

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        var audioVisualizer: Visualizer? = null
        if (hasPermission) {
            try {
                Log.d("Visualizer", "Initializing Visualizer with audioSessionId: $audioSessionId")

                audioVisualizer = Visualizer(audioSessionId).apply {
                    captureSize = Visualizer.getCaptureSizeRange()[1]
                    setDataCaptureListener(
                        object : Visualizer.OnDataCaptureListener {
                            override fun onWaveFormDataCapture(
                                visualizer: Visualizer?,
                                waveform: ByteArray?,
                                samplingRate: Int
                            ) {
                                // Not used for frequency bar visualizer
                            }

                            override fun onFftDataCapture(
                                visualizer: Visualizer?,
                                fft: ByteArray?,
                                samplingRate: Int
                            ) {
                                if (fft == null || fft.size < 4) return
                                val fftBins = fft.size / 2
                                val maxUsableBin = (fftBins * 0.70f).toInt().coerceAtLeast(32)
                                val raw = FloatArray(barCount)

                                for (i in 0 until barCount) {
                                    val progress = i.toFloat() / barCount
                                    val startBin = (1 + progress.pow(1.8f) * (maxUsableBin - 2)).toInt().coerceIn(1, maxUsableBin - 2)
                                    val endBin = (1 + ((i + 1).toFloat() / barCount).pow(1.8f) * (maxUsableBin - 2)).toInt().coerceIn(startBin + 1, maxUsableBin - 1)

                                    var maxMag = 0f
                                    for (b in startBin until endBin) {
                                        val r = fft[2 * b].toFloat()
                                        val im = fft[2 * b + 1].toFloat()
                                        val mag = hypot(r, im)
                                        if (mag > maxMag) maxMag = mag
                                    }

                                    // Коэффициент компенсации высоких частот (Treble Boost)
                                    val trebleBoost = 1f + progress * 1.5f
                                    val boostedMag = maxMag * trebleBoost

                                    val level = (log10(boostedMag + 1f) / 2.2f).coerceIn(0.08f, 0.95f)
                                    raw[i] = level
                                }

                                val smoothed = FloatArray(barCount)
                                val newPeaks = FloatArray(barCount)

                                for (i in 0 until barCount) {
                                    val target = raw[i]
                                    val prev = barHeights.getOrElse(i) { 0.08f }
                                    val smoothedVal = if (target > prev) {
                                        prev * 0.3f + target * 0.7f
                                    } else {
                                        (prev * 0.7f + target * 0.3f).coerceAtLeast(0.08f)
                                    }
                                    smoothed[i] = smoothedVal

                                    val prevPeak = peakHeights.getOrElse(i) { 0.08f }
                                    val peakVal = if (smoothedVal >= prevPeak) {
                                        smoothedVal
                                    } else {
                                        (prevPeak - 0.025f).coerceAtLeast(smoothedVal)
                                    }
                                    newPeaks[i] = peakVal
                                }

                                barHeights = smoothed
                                peakHeights = newPeaks
                            }
                        },
                        Visualizer.getMaxCaptureRate() / 2,
                        false,
                        true
                    )
                    enabled = true
                }
            } catch (e: Exception) {
                Log.w("Visualizer", "Error creating Visualizer for audioSessionId $audioSessionId: ${e.message}")
            }
        }

        onDispose {
            try {
                audioVisualizer?.enabled = false
                audioVisualizer?.release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .background(color = blue34)
    ) {
        val width = size.width
        val height = size.height
        val gap = 3.5.dp.toPx()
        val totalGaps = (barCount - 1) * gap
        val barWidth = ((width - totalGaps) / barCount).coerceAtLeast(2.dp.toPx())
        val peakBlockHeight = 3.dp.toPx()
        val peakGap = 2.dp.toPx()

        for (i in 0 until barCount) {
            val left = i * (barWidth + gap)

            val magnitude = if (i < barHeights.size) barHeights[i] else 0.08f
            val currentBarHeight = (height * magnitude).coerceAtLeast(4.dp.toPx())
            val top = height - currentBarHeight

            // Отрисовка основного столбца
            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, currentBarHeight),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )

            // Отрисовка верхнего пикового кубика (пик-индикатора)
            val peakMag = if (i < peakHeights.size) peakHeights[i] else magnitude
            val targetPeakY = height - (height * peakMag)
            val peakTop = (targetPeakY - peakBlockHeight).coerceAtMost(top - peakBlockHeight - peakGap).coerceAtLeast(0f)

            drawRoundRect(
                color = peakColor,
                topLeft = Offset(left, peakTop),
                size = Size(barWidth, peakBlockHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}
