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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import com.google.firebase.auth.FirebaseAuth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AvaApplicationContext.initialize(applicationContext)
        setContent { AvaHome(this) }
    }
}

@Composable
private fun AvaHome(activity: ComponentActivity) {
    var serverStatus by remember { mutableStateOf("برای بررسی ارتباط با سرور، دکمه زیر را بزن.") }
    var checkingServer by remember { mutableStateOf(false) }
    var authStatus by remember { mutableStateOf("در حال بررسی نشست قبلی…") }
    var signingIn by remember { mutableStateOf(false) }
    var signedIn by remember { mutableStateOf(false) }
    var memoryDraft by remember { mutableStateOf("") }
    var memories by remember { mutableStateOf<List<AvaMemory>>(emptyList()) }
    var memoryStatus by remember { mutableStateOf("برای دیدن حافظه شخصی، ابتدا وارد حساب Google شو.") }
    var loadingMemories by remember { mutableStateOf(false) }
    var savingMemory by remember { mutableStateOf(false) }
    var chatMode by remember {
        mutableStateOf(
            if (activity.getSharedPreferences("ava_settings", android.content.Context.MODE_PRIVATE)
                    .getBoolean("local_mode", false)) ChatMode.LOCAL else ChatMode.ONLINE
        )
    }
    val scope = rememberCoroutineScope()
    val bg = Brush.verticalGradient(listOf(Color(0xFF17152B), Color(0xFF0B0D16), Color(0xFF101A22)))

    fun loadMemories() {
        if (chatMode == ChatMode.LOCAL) return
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

    LaunchedEffect(chatMode) {
        if (chatMode == ChatMode.LOCAL) {
            authStatus = "حالت آفلاین فعال است؛ هیچ درخواست ورود یا چت به سرور ارسال نمی‌شود."
            memoryStatus = "حافظه آنلاین در حالت آفلاین غیرفعال است."
            return@LaunchedEffect
        }
        val existingUser = FirebaseAuth.getInstance().currentUser
        if (existingUser == null) {
            authStatus = "برای ورود امن، حساب Google را متصل کن."
        } else {
            try {
                val token = existingUser.getIdToken(false).await().token
                if (token != null) {
                    val backendStatus = AvaApi.verifySession(token)
                    signedIn = true
                    authStatus = "نشست قبلی بازیابی شد: ${existingUser.displayName ?: existingUser.email ?: "حساب Google"}\n$backendStatus"
                    loadMemories()
                } else {
                    authStatus = "حساب Google موجود است، اما دریافت توکن ورود ناموفق بود."
                }
            } catch (error: Exception) {
                authStatus = "بازیابی نشست قبلی ناموفق بود: ${error.localizedMessage ?: "خطای نامشخص"}"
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
                    Text(if (chatMode == ChatMode.LOCAL) "آفلاین" else "آنلاین", color = if (chatMode == ChatMode.LOCAL) Color(0xFF79D9D0) else Color(0xFF79D9D0), fontSize = 12.sp)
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            chatMode = ChatMode.LOCAL
                            activity.getSharedPreferences("ava_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("local_mode", true).apply()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = if (chatMode == ChatMode.LOCAL) Color(0xFF496C68) else Color(0xFF34304C))
                    ) { Text("حالت آفلاین") }
                    OutlinedButton(
                        onClick = {
                            chatMode = ChatMode.ONLINE
                            activity.getSharedPreferences("ava_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("local_mode", false).apply()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("حالت آنلاین") }
                }
                if (chatMode == ChatMode.ONLINE) {
                Button(
                    onClick = {
                        scope.launch {
                            signingIn = true
                            authStatus = GoogleAuth.signIn(activity)
                            signingIn = false
                            if (authStatus.startsWith("ورود موفق")) { signedIn = true; loadMemories() }
                        }
                    },
                    enabled = !signingIn,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (signingIn) "در حال ورود با Google…" else if (signedIn) "حساب Google متصل است" else "ورود با حساب Google")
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

                AnamAvatarPanel(activity)
                }
                if (chatMode == ChatMode.LOCAL) LocalModelManagerPanel()
                ChatPanel(chatMode)
                Text("گفت‌وگوی متنی آزمایشی — امکانات صوتی و تصویری در مراحل بعدی", Modifier.padding(top = 10.dp, bottom = 12.dp), color = Color(0xFF777D93), fontSize = 10.sp, textAlign = TextAlign.Center)
            }
        }
    }
}


@Composable
private fun ChatPanel(mode: ChatMode) {
    data class ChatLine(val fromUser: Boolean, val text: String)
    val messages = remember { mutableStateListOf<ChatLine>() }
    var draft by remember { mutableStateOf("") }
    var conversationId by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var speakingMessageIndex by remember { mutableIntStateOf(-1) }
    var historyReady by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("پیام خود را بنویس و برای آوا بفرست.") }
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext

    LaunchedEffect(mode) {
        historyReady = false
        if (mode == ChatMode.LOCAL) {
            val restored = withContext(Dispatchers.IO) {
                val store = LocalConversationStore.get(appContext)
                val latestId = store.latestConversationId()
                latestId?.let { it to store.readConversation(it) }
            }
            messages.clear()
            conversationId = restored?.first
            val storedMessages = restored?.second.orEmpty()
            storedMessages.forEach { item ->
                messages.add(ChatLine(item.role == "user", item.content))
            }
            val exchanges = storedMessages.chunked(2).mapNotNull { pair ->
                if (pair.size == 2 && pair[0].role == "user" && pair[1].role == "assistant") {
                    pair[0].content to pair[1].content
                } else null
            }
            if (!restored?.first.isNullOrBlank()) {
                LocalChatEngine.restoreConversation(restored!!.first, exchanges)
            }
            status = if (storedMessages.isEmpty()) {
                "گفت‌وگوی آفلاین روی همین دستگاه ذخیره می‌شود."
            } else {
                "آخرین گفت‌وگوی آفلاین بازیابی شد."
            }
            historyReady = true
        } else {
            // Release the native LLM when switching online to return its RAM to Android.
            withContext(Dispatchers.IO) {
                LocalChatEngine.release()
            }
            messages.clear()
            conversationId = null
            status = "گفت‌وگوی آنلاین آماده است."
            historyReady = true
        }
    }

    val engine: ChatEngine = remember(mode) {
        if (mode == ChatMode.LOCAL) LocalChatEngine else OnlineChatEngine
    }

    Card(
        Modifier.fillMaxWidth().padding(top = 18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1E2D)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(if (mode == ChatMode.LOCAL) "گفت‌وگوی آفلاین با آوا" else "گفت‌وگوی آنلاین با آوا", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Column(
                Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 360.dp)
                    .verticalScroll(rememberScrollState()).padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    Text("سلام! هر سؤالی داری اینجا بپرس.", color = Color(0xFFAAAFC5), fontSize = 13.sp)
                }
                messages.forEachIndexed { index, line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.Start else Arrangement.End) {
                        Column(horizontalAlignment = if (line.fromUser) Alignment.Start else Alignment.End) {
                            Surface(
                                color = if (line.fromUser) Color(0xFF34304C) else Color(0xFF203B3B),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    line.text,
                                    Modifier.widthIn(max = 280.dp).padding(12.dp),
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp
                                )
                            }
                            if (mode == ChatMode.LOCAL && !line.fromUser && !line.text.startsWith("خطا:")) {
                                TextButton(
                                    onClick = {
                                        if (speakingMessageIndex == -1) {
                                            speakingMessageIndex = index
                                            scope.launch {
                                                status = "آوا در حال خواندن پاسخ است…"
                                                try {
                                                    LocalSpeechSynthesizer.speak(appContext, line.text)
                                                    status = "خواندن پاسخ تمام شد."
                                                } catch (error: Exception) {
                                                    status = error.localizedMessage ?: "پخش پاسخ صوتی ناموفق بود."
                                                } finally {
                                                    speakingMessageIndex = -1
                                                }
                                            }
                                        }
                                    },
                                    enabled = speakingMessageIndex == -1,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (speakingMessageIndex == index) "در حال خواندن…" else "🔊 بلندخوانی پاسخ",
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (mode == ChatMode.LOCAL) {
                LocalSpeechPanel(onTranscript = { recognized ->
                    draft = if (draft.isBlank()) recognized else "${draft.trim()} $recognized"
                })
                LocalSpeechOutputPanel()
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                placeholder = { Text("پیامت را برای آوا بنویس…") },
                enabled = !sending,
                minLines = 2,
                maxLines = 4
            )
            Button(
                onClick = {
                    val message = draft.trim()
                    if (message.isNotEmpty() && !sending) {
                        draft = ""
                        messages.add(ChatLine(true, message))
                        scope.launch {
                            sending = true
                            status = "آوا در حال پاسخ دادن است…"
                            try {
                                val response = engine.send(message, conversationId)
                                if (mode == ChatMode.LOCAL) {
                                    withContext(Dispatchers.IO) {
                                        LocalConversationStore.get(appContext).saveExchange(
                                            response.conversationId,
                                            message,
                                            response.reply
                                        )
                                    }
                                }
                                conversationId = response.conversationId
                                messages.add(ChatLine(false, response.reply))
                                status = if (mode == ChatMode.LOCAL) {
                                    "پاسخ دریافت شد و مکالمه روی دستگاه ذخیره شد."
                                } else {
                                    "پاسخ دریافت شد."
                                }
                            } catch (error: Exception) {
                                status = error.localizedMessage ?: "ارسال پیام ناموفق بود."
                                messages.add(ChatLine(false, "خطا: $status"))
                            } finally {
                                sending = false
                            }
                        }
                    }
                },
                enabled = draft.isNotBlank() && !sending && historyReady,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (sending) "در حال ارسال…" else "ارسال پیام")
            }
            Text(status, Modifier.fillMaxWidth().padding(top = 8.dp), color = Color(0xFF79D9D0), fontSize = 12.sp)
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
