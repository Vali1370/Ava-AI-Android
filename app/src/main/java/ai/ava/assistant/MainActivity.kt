package ai.ava.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AvaHome(this) }
    }
}

@Composable
private fun AvaHome(activity: ComponentActivity) {
    var message by remember { mutableStateOf("") }
    var sentText by remember { mutableStateOf("") }
    var serverStatus by remember { mutableStateOf("برای بررسی ارتباط با سرور، دکمه زیر را بزن.") }
    var checkingServer by remember { mutableStateOf(false) }
    var authStatus by remember { mutableStateOf("برای ورود امن، حساب Google را متصل کن.") }
    var signingIn by remember { mutableStateOf(false) }
    var memoryDraft by remember { mutableStateOf("") }
    var memories by remember { mutableStateOf<List<AvaMemory>>(emptyList()) }
    var memoryStatus by remember { mutableStateOf("برای دیدن حافظه شخصی، ابتدا وارد حساب Google شو.") }
    var loadingMemories by remember { mutableStateOf(false) }
    var savingMemory by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val bg = Brush.verticalGradient(listOf(Color(0xFF17152B), Color(0xFF0B0D16), Color(0xFF101A22)))

    fun loadMemories() {
        scope.launch {
            loadingMemories = true
            try {
                memories = AvaApi.listMemories()
                memoryStatus = if (memories.isEmpty()) "هنوز چیزی در حافظه ذخیره نشده است." else "حافظه‌های شخصی حساب تو"
            } catch (error: Exception) {
                memoryStatus = error.localizedMessage ?: "دریافت حافظه‌ها ناموفق بود."
            } finally {
                loadingMemories = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB7A1FF), secondary = Color(0xFF79D9D0))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0D16)) {
            Column(
                Modifier.fillMaxSize().background(bg).verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(Brush.linearGradient(listOf(Color(0xFF9B7BFF), Color(0xFF4DCFC3))), CircleShape), contentAlignment = Alignment.Center) {
                        Text("A", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Ava AI", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text("دستیار هوشمند فارسی", color = Color(0xFFAAAFC5), fontSize = 12.sp)
                    }
                    Text("آنلاین", color = Color(0xFF79D9D0), fontSize = 12.sp)
                }
                Box(
                    Modifier.size(142.dp).background(
                        Brush.radialGradient(listOf(Color(0xFF7662C9), Color(0xFF26243F), Color.Transparent)), CircleShape
                    ), contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(98.dp).background(Brush.linearGradient(listOf(Color(0xFFB69AFF), Color(0xFF65D7CC))), CircleShape), contentAlignment = Alignment.Center) {
                        Text("A", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Light)
                    }
                }
                Text("سلام، من آوا هستم", Modifier.padding(top = 20.dp), color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text(
                    "می‌توانیم فارسی صحبت کنیم، فایل‌هایت را بررسی کنیم و با هم جست‌وجو کنیم.",
                    Modifier.padding(top = 10.dp, bottom = 20.dp),
                    color = Color(0xFFB6B9CA), textAlign = TextAlign.Center, lineHeight = 24.sp
                )
                Button(
                    onClick = {
                        scope.launch {
                            signingIn = true
                            authStatus = GoogleAuth.signIn(activity)
                            signingIn = false
                            if (authStatus.startsWith("ورود موفق")) loadMemories()
                        }
                    },
                    enabled = !signingIn,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (signingIn) "در حال ورود با Google…" else "ورود با حساب Google")
                }
                Text(authStatus, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), color = Color(0xFFB7A1FF), fontSize = 12.sp, textAlign = TextAlign.Center)

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            checkingServer = true
                            serverStatus = AvaApi.checkHealth()
                            checkingServer = false
                        }
                    },
                    enabled = !checkingServer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (checkingServer) "در حال بررسی…" else "بررسی اتصال سرور")
                }
                Text(serverStatus, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), color = Color(0xFF79D9D0), fontSize = 12.sp, textAlign = TextAlign.Center)

                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1E2D)), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("حافظه شخصی آوا", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            IconButton(onClick = { loadMemories() }, enabled = !loadingMemories) {
                                Icon(Icons.Default.Refresh, contentDescription = "به‌روزرسانی", tint = Color(0xFF79D9D0))
                            }
                        }
                        Text("یادداشت‌ها فقط برای حساب واردشده ذخیره می‌شوند.", color = Color(0xFFAAAFC5), fontSize = 12.sp)
                        OutlinedTextField(
                            value = memoryDraft,
                            onValueChange = { memoryDraft = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            placeholder = { Text("مثلاً علایق یا نکته‌ای که آوا باید به خاطر بسپارد…") },
                            minLines = 2,
                            maxLines = 4
                        )
                        Button(
                            onClick = {
                                val draft = memoryDraft.trim()
                                if (draft.isNotEmpty()) {
                                    scope.launch {
                                        savingMemory = true
                                        try {
                                            AvaApi.saveMemory(draft)
                                            memoryDraft = ""
                                            memoryStatus = "در حافظه شخصی ذخیره شد."
                                            memories = AvaApi.listMemories()
                                        } catch (error: Exception) {
                                            memoryStatus = error.localizedMessage ?: "ذخیره حافظه ناموفق بود."
                                        } finally {
                                            savingMemory = false
                                        }
                                    }
                                }
                            },
                            enabled = memoryDraft.isNotBlank() && !savingMemory,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        ) {
                            Text(if (savingMemory) "در حال ذخیره…" else "ذخیره در حافظه")
                        }
                        Text(memoryStatus, color = Color(0xFF79D9D0), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                        memories.forEach { item ->
                            Row(
                                Modifier.fillMaxWidth().padding(top = 10.dp).background(Color(0xFF282B3D), RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.content, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    scope.launch {
                                        try {
                                            AvaApi.deleteMemory(item.id)
                                            memories = memories.filterNot { it.id == item.id }
                                            memoryStatus = "یادداشت حذف شد."
                                        } catch (error: Exception) {
                                            memoryStatus = error.localizedMessage ?: "حذف ناموفق بود."
                                        }
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "حذف حافظه", tint = Color(0xFFFF8A9B))
                                }
                            }
                        }
                    }
                }

                if (sentText.isNotBlank()) {
                    Card(Modifier.fillMaxWidth().padding(top = 16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF24243A))) {
                        Text(sentText, Modifier.fillMaxWidth().padding(16.dp), color = Color.White, textAlign = TextAlign.End)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("گفت‌وگوی صوتی", Icons.Default.Mic, Modifier.weight(1f))
                    ActionTile("گفت‌وگوی تصویری", Icons.Default.VideoCall, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { sentText = "قابلیت افزودن فایل در مرحله بعد فعال می‌شود." }) {
                        Icon(Icons.Default.AttachFile, contentDescription = "افزودن فایل", tint = Color(0xFFB7A1FF))
                    }
                    OutlinedTextField(
                        value = message, onValueChange = { message = it }, modifier = Modifier.weight(1f),
                        placeholder = { Text("پیامت را بنویس…", color = Color(0xFF85899F)) },
                        shape = RoundedCornerShape(24.dp), singleLine = true
                    )
                    IconButton(onClick = {
                        if (message.isNotBlank()) {
                            sentText = "پیام شما: $message\nاتصال هوش مصنوعی در مرحله بعد فعال می‌شود."
                            message = ""
                        }
                    }) {
                        Icon(Icons.Default.Send, contentDescription = "ارسال", tint = Color(0xFF79D9D0))
                    }
                }
                Text("نسخه آزمایشی — گفت‌وگوی هوشمند و صوت/تصویر هنوز متصل نشده‌اند", Modifier.padding(top = 10.dp, bottom = 12.dp), color = Color(0xFF777D93), fontSize = 10.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ActionTile(title: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1E2D)), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = Color(0xFFB7A1FF), modifier = Modifier.size(26.dp))
            Text(title, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
