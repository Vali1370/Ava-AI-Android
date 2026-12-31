package ai.ava.assistant

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

private const val SPEECH_SAMPLE_RATE = 16_000
private const val SPEECH_CAPTURE_SECONDS = 6

@Composable
fun LocalSpeechPanel(onTranscript: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("برای ورود صوتی فارسی، مدل شنوا را یک‌بار دانلود کن.") }

    fun startRecognition() {
        if (recording || downloading) return
        scope.launch {
            recording = true
            status = "در حال ضبط صدا؛ تا ۶ ثانیه صحبت کن…"
            try {
                val samples = withContext(Dispatchers.IO) { captureSpeech() }
                status = "برای آزادشدن حافظه، موتور زبانی موقتاً بسته می‌شود…"
                // Keep the conversation text in memory/SQLite, but release the large native LLM
                // before loading the ASR model on memory-constrained phones.
                withContext(Dispatchers.IO) {
                    LocalChatEngine.release()
                }
                status = "صدا ضبط شد؛ تشخیص فارسی به‌صورت آفلاین در حال انجام است…"
                val transcript = LocalSpeechRecognizer.transcribe(context, samples)
                if (transcript.isBlank()) {
                    status = "گفتاری تشخیص داده نشد؛ نزدیک‌تر و واضح‌تر صحبت کن."
                } else {
                    onTranscript(transcript)
                    status = "گفتار فارسی تشخیص داده شد و به کادر پیام منتقل شد."
                }
            } catch (error: Exception) {
                status = error.localizedMessage ?: "ضبط یا تشخیص گفتار ناموفق بود."
            } finally {
                recording = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecognition()
        else status = "برای ضبط گفتار، اجازه دسترسی به میکروفون لازم است."
    }

    LaunchedEffect(Unit) {
        installed = runCatching { LocalSpeechModelStore.isInstalledAndValid(context) }
            .getOrDefault(false)
        if (installed) status = "مدل فارسی شنوا آماده است؛ می‌توانی صحبت کنی."
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF202538))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("ورودی صوتی فارسی آفلاین", color = Color.White, fontSize = 15.sp)
            Text(
                "Shenava Rizeh · حدود ۱۱۷ مگابایت · پردازش روی دستگاه",
                color = Color(0xFFAAAFC5),
                fontSize = 11.sp
            )
            if (downloading) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Text(status, color = Color(0xFF79D9D0), fontSize = 12.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!installed) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !downloading && !recording,
                        onClick = {
                            scope.launch {
                                downloading = true
                                progress = 0f
                                status = "در حال بررسی فضای ذخیره‌سازی…"
                                try {
                                    val required = LocalSpeechModelStore.MODEL_SIZE_HINT_BYTES + 80L * 1024L * 1024L
                                    if (context.filesDir.usableSpace < required) {
                                        throw IllegalStateException("برای مدل گفتار حداقل حدود ۲۰۰ مگابایت فضای خالی لازم است.")
                                    }
                                    status = "در حال دریافت مدل شنوا؛ اتصال اینترنت لازم است…"
                                    LocalSpeechModelStore.download(context) { stage, bytes, total ->
                                        if (total > 0L) progress = (bytes.toFloat() / total).coerceIn(0f, 1f)
                                        status = "$stage: ${bytes / (1024 * 1024)} از ${if (total > 0L) total / (1024 * 1024) else "?"} مگابایت"
                                    }
                                    installed = true
                                    progress = 1f
                                    status = "مدل دانلود و SHA-256 آن تأیید شد؛ آماده تشخیص گفتار است."
                                } catch (error: Exception) {
                                    status = error.localizedMessage ?: "دریافت مدل ناموفق بود."
                                } finally {
                                    downloading = false
                                }
                            }
                        }
                    ) {
                        Text(if (downloading) "در حال دانلود…" else "دانلود مدل گفتار")
                    }
                } else {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = !recording && !downloading,
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) startRecognition()
                            else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    ) {
                        Text(if (recording) "در حال گوش‌دادن…" else "🎙 صحبت کن")
                    }
                }
            }
        }
    }
}

private fun captureSpeech(): FloatArray {
    val minBuffer = AudioRecord.getMinBufferSize(
        SPEECH_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    )
    check(minBuffer > 0) { "ضبط صدای ۱۶ کیلوهرتز روی این دستگاه در دسترس نیست." }

    val recorder = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        SPEECH_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        max(minBuffer, 8_192)
    )
    check(recorder.state == AudioRecord.STATE_INITIALIZED) {
        recorder.release()
        "راه‌اندازی میکروفون ناموفق بود."
    }

    val pcm = ShortArray(SPEECH_SAMPLE_RATE * SPEECH_CAPTURE_SECONDS)
    var offset = 0
    try {
        recorder.startRecording()
        while (offset < pcm.size) {
            val count = recorder.read(
                pcm,
                offset,
                min(4_096, pcm.size - offset),
                AudioRecord.READ_BLOCKING
            )
            if (count > 0) offset += count
            else if (count < 0) throw IllegalStateException("خواندن صدای میکروفون ناموفق بود: $count")
        }
    } finally {
        runCatching { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
        recorder.release()
    }

    check(offset > SPEECH_SAMPLE_RATE / 2) { "صدای ضبط‌شده خیلی کوتاه بود." }
    return FloatArray(offset) { index -> pcm[index] / 32768.0f }
}
