package vet.buffalo.scanner.screens

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.ui.theme.*

data class ScanToneOption(
    val label: String,
    val toneType: Int,
    val description: String
)

private val TONE_OPTIONS = listOf(
    ScanToneOption("Low Buzz",      1500, "1.5 kHz square wave"),
    ScanToneOption("Standard Beep", 2400, "2.4 kHz — default buzzer tone"),
    ScanToneOption("Medium Buzz",   3000, "3 kHz square wave"),
    ScanToneOption("High Beep",     3500, "3.5 kHz — sharp, audible beep"),
    ScanToneOption("Alert",         4000, "4 kHz — high alert tone"),
    ScanToneOption("None",            -1, "No sound — vibration only"),
)

@Composable
fun SettingsScreen(
    currentTone: Int,
    onToneSelected: (Int) -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE9E9E9))
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Scan Sound",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        )
        Text(
            "Choose the sound that plays when a tag is scanned",
            fontSize = 13.sp,
            color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )

        TONE_OPTIONS.forEach { option ->
            val isSelected = currentTone == option.toneType
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onToneSelected(option.toneType)
                        if (option.toneType != -1) previewTone(option.toneType)
                    },
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) Primary.copy(alpha = 0.08f) else Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 0.dp),
                border = if (isSelected)
                    androidx.compose.foundation.BorderStroke(2.dp, Primary)
                else
                    androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) Primary.copy(alpha = 0.15f)
                                else Color(0xFFF5F5F5)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (option.toneType == -1) Icons.Default.VolumeOff
                            else Icons.Default.VolumeUp,
                            contentDescription = null,
                            tint = if (isSelected) Primary else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            option.label,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Primary else TextPrimary
                        )
                        Text(
                            option.description,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    if (option.toneType != -1) {
                        IconButton(
                            onClick = { previewTone(option.toneType) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = "Preview",
                                tint = Primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (isSelected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = Primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun previewTone(frequencyHz: Int) {
    if (frequencyHz <= 0) return
    playSquareWave(frequencyHz, durationMs = 500)
}

/**
 * Generate and play a square wave via AudioTrack.
 * Square waves drive piezo buzzers far more effectively than sine-based ToneGenerator tones.
 */
fun playSquareWave(frequencyHz: Int, durationMs: Int = 300, sampleRate: Int = 44100) {
    Thread {
        try {
            val numSamples = sampleRate * durationMs / 1000
            val samples = ShortArray(numSamples)
            val samplesPerCycle = sampleRate / frequencyHz
            val amplitude: Short = Short.MAX_VALUE

            for (i in 0 until numSamples) {
                samples[i] = if ((i % samplesPerCycle) < samplesPerCycle / 2) amplitude else (-amplitude).toShort()
            }

            val bufferSize = samples.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 50)
            track.stop()
            track.release()
        } catch (_: Exception) { }
    }.start()
}
