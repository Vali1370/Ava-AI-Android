package ai.ava.assistant

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun LocalSpeechOutputPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var text by remember { mutableStateOf("سلام، من آوا هستم. خوشحالم که با هم صحبت می‌کنیم.") }
    var status by remember { mutableStateOf("برای فعال‌کردن صدای فارسی، مدل را یک‌بار دانلود کن.") }

    LaunchedEffect(Unit) {
        installed = LocalTtsModelStore.isInstalledAndValid(context)
        if (installed) status = "صدای فارسی آوا آماده است؛ پخش آزمایشی را بزن."
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF202538))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("خروجی صوتی فارسی آفلاین", color = Color.White, fontSize = 15.sp)
            Text("Piper VITS · صدای مردانه Gyro · حدود ۶۴ مگابایت · پردازش روی دستگاه",
                color = Color(0xFFAAAFC5), fontSize = 11.sp)
            if (busy && !installed) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Text(status, color = Color(0xFF79D9D0), fontSize = 12.sp)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(700) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("متنی که آوا بخواند") },
                minLines = 2,
                maxLines = 4,
                enabled = !busy
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!installed) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                progress = 0f
                                try {
                                    val required = LocalTtsModelStore.MODEL_SIZE_HINT_BYTES + 80L * 1024L * 1024L
                                    if (context.filesDir.usableSpace < required) {
                                        throw IllegalStateException("برای دریافت مدل صدا حداقل حدود ۱۴۵ مگابایت فضای خالی لازم است.")
                                    }
                                    status = "در حال دانلود مدل صدای فارسی…"
                                    LocalTtsModelStore.download(context) { _, bytes, total ->
                                        if (total > 0L) progress = (bytes.toFloat() / total).coerceIn(0f, 1f)
                                    }
                                    installed = true
                                    progress = 1f
                                    status = "مدل صدای مردانه دانلود و SHA-256 آن تأیید شد."
                                } catch (error: Exception) {
                                    status = error.localizedMessage ?: "دانلود مدل صدا ناموفق بود."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) { Text("دانلود صدای مردانه") }
                } else {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !busy && text.isNotBlank(),
                        onClick = {
                            scope.launch {
                                busy = true
                                status = "آوا در حال ساخت و پخش صدای فارسی است…"
                                try {
                                    LocalSpeechSynthesizer.speak(context, text)
                                    status = "پخش صوتی تمام شد."
                                } catch (error: Exception) {
                                    status = error.localizedMessage ?: "تولید صدای فارسی ناموفق بود."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) { Text(if (busy) "در حال پخش…" else "🔊 پخش آزمایشی") }
                }
            }
        }
    }
}
