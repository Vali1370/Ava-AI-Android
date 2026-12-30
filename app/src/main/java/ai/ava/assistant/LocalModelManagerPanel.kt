package ai.ava.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LocalModelManagerPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloaded by remember { mutableLongStateOf(0L) }
    var total by remember { mutableLongStateOf(LocalModelStore.MODEL_SIZE_BYTES) }
    var status by remember {
        mutableStateOf("برای گفت‌وگوی محلی، ابتدا مدل Qwen را دریافت کن.")
    }

    LaunchedEffect(Unit) {
        installed = runCatching {
            LocalModelStore.isInstalledAndValid(context)
        }.getOrDefault(false)
        if (installed) status = "مدل دانلود و اعتبارسنجی شده است؛ موتور تولید پاسخ هنوز در حال اتصال است."
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1E2D))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("مدیریت مدل آفلاین", color = Color.White, fontSize = 17.sp)
            Text(
                "Qwen3-1.7B · Q4_K_M · حدود ۱٫۲۸ گیگابایت",
                color = Color(0xFFAAAFC5),
                fontSize = 12.sp
            )
            if (downloading) {
                val fraction = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    "${formatBytes(downloaded)} از ${if (total > 0L) formatBytes(total) else "نامشخص"}",
                    color = Color(0xFF79D9D0),
                    fontSize = 12.sp
                )
            }
            Text(status, color = Color(0xFF79D9D0), fontSize = 12.sp)
            Button(
                onClick = {
                    if (!downloading && !installed) {
                        scope.launch {
                            downloading = true
                            downloaded = 0L
                            status = "در حال بررسی فضای ذخیره‌سازی…"
                            try {
                                val required = LocalModelStore.MODEL_SIZE_BYTES + 250L * 1024L * 1024L
                                if (context.filesDir.usableSpace < required) {
                                    throw IllegalStateException("فضای خالی کافی نیست؛ حداقل حدود ۱٫۵ گیگابایت فضا لازم است.")
                                }
                                status = "در حال دریافت مدل؛ اتصال اینترنت لازم است…"
                                LocalModelStore.download(context) { bytes, contentLength ->
                                    downloaded = bytes
                                    if (contentLength > 0L) total = contentLength
                                }
                                installed = true
                                status = "مدل با موفقیت دریافت و SHA-256 آن تأیید شد. موتور استنتاج هنوز متصل نشده است."
                            } catch (error: Exception) {
                                status = error.localizedMessage ?: "دریافت مدل ناموفق بود."
                            } finally {
                                downloading = false
                            }
                        }
                    }
                },
                enabled = !downloading && !installed,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when {
                        downloading -> "در حال دریافت…"
                        installed -> "مدل نصب و تأیید شده"
                        else -> "دانلود مدل آفلاین"
                    }
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}
