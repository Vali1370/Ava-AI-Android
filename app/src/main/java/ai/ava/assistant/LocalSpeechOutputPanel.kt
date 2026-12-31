package ai.ava.assistant

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
    val preferences = remember { context.getSharedPreferences("ava_tts_preferences", android.content.Context.MODE_PRIVATE) }
    var selectedVoice by remember { mutableStateOf(preferences.getString("voice", "gyro") ?: "gyro") }
    var maleInstalled by remember { mutableStateOf(false) }
    var femaleInstalled by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var text by remember { mutableStateOf("سلام، من آوا هستم. خوشحالم که با هم صحبت می‌کنیم.") }
    var status by remember { mutableStateOf("صدای دلخواهت را انتخاب کن و در صورت نیاز مدلش را دانلود کن.") }
    val selectedInstalled = if (selectedVoice == "gyro") maleInstalled else femaleInstalled

    fun chooseVoice(voice: String) {
        selectedVoice = voice
        preferences.edit().putString("voice", voice).apply()
        status = when (voice) {
            "parisa" -> "صدای زنانهٔ پریسا انتخاب شد."
            "mana" -> "صدای زنانهٔ مانا انتخاب شد."
            else -> "صدای مردانهٔ Gyro انتخاب شد."
        }
    }

    LaunchedEffect(Unit) {
        val hasMale = LocalTtsModelStore.isInstalledAndValid(context)
        val hasFemale = TinyAvaFemaleModelStore.isInstalled(context)
        maleInstalled = hasMale
        femaleInstalled = hasFemale
        val chosenIsInstalled = if (selectedVoice == "gyro") hasMale else hasFemale
        status = if (chosenIsInstalled) "مدل صدای انتخاب‌شده آماده است." else "برای صدای انتخاب‌شده، مدل را یک‌بار دانلود کن."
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
            Text("سه صدای فارسی؛ انتخاب و نگهداری روی خود گوشی", color = Color(0xFFAAAFC5), fontSize = 11.sp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(
                    "gyro" to "مردانه · Gyro",
                    "parisa" to "زنانه · پریسا",
                    "mana" to "زنانه · مانا (صدای استودیویی)"
                ).forEach { (id, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { chooseVoice(id) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedVoice == id, onClick = { chooseVoice(id) }, enabled = !busy)
                        Text(label, color = Color.White, fontSize = 13.sp)
                    }
                }
            }
            Text(
                when (selectedVoice) {
                    "parisa" -> "tiny-ava v2 · زنانه · حدود ۴۵ مگابایت دانلود"
                    "mana" -> "tiny-ava v2 · زنانه · حدود ۴۵ مگابایت دانلود"
                    else -> "Piper VITS · مردانه · حدود ۶۴ مگابایت دانلود"
                },
                color = Color(0xFFAAAFC5), fontSize = 11.sp
            )
            if (busy && !selectedInstalled) {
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
                if (!selectedInstalled) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                progress = 0f
                                try {
                                    if (selectedVoice == "gyro") {
                                        val required = LocalTtsModelStore.MODEL_SIZE_HINT_BYTES + 80L * 1024L * 1024L
                                        check(context.filesDir.usableSpace >= required) {
                                            "برای دریافت مدل صدای مردانه حدود ۱۴۵ مگابایت فضای خالی لازم است."
                                        }
                                        status = "در حال دانلود صدای مردانهٔ Gyro…"
                                        LocalTtsModelStore.download(context) { _, bytes, total ->
                                            if (total > 0L) progress = (bytes.toFloat() / total).coerceIn(0f, 1f)
                                        }
                                        maleInstalled = true
                                    } else {
                                        check(context.filesDir.usableSpace >= 100L * 1024L * 1024L) {
                                            "برای دریافت مدل صدای زنانه حدود ۱۰۰ مگابایت فضای خالی لازم است."
                                        }
                                        status = "در حال دانلود مدل صدای زنانهٔ tiny-ava…"
                                        TinyAvaFemaleModelStore.download(context) { bytes, total ->
                                            if (total > 0L) progress = (bytes.toFloat() / total).coerceIn(0f, 1f)
                                        }
                                        femaleInstalled = true
                                    }
                                    progress = 1f
                                    status = "مدل دانلود و اعتبارسنجی شد؛ اکنون پخش آزمایشی را بزن."
                                } catch (error: Exception) {
                                    status = error.localizedMessage ?: "دانلود مدل صدا ناموفق بود."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) { Text("دانلود مدل صدا") }
                } else {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !busy && text.isNotBlank(),
                        onClick = {
                            scope.launch {
                                busy = true
                                status = "آوا در حال ساخت و پخش صدای انتخاب‌شده است…"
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
