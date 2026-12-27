package ai.ava.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Mic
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
    val scope = rememberCoroutineScope()
    val bg = Brush.verticalGradient(listOf(Color(0xFF17152B), Color(0xFF0B0D16), Color(0xFF101A22)))
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB7A1FF), secondary = Color(0xFF79D9D0))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0D16)) {
            Column(
                Modifier.fillMaxSize().background(bg).padding(20.dp),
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
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(154.dp).background(
                        Brush.radialGradient(listOf(Color(0xFF7662C9), Color(0xFF26243F), Color.Transparent)), CircleShape
                    ), contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(104.dp).background(Brush.linearGradient(listOf(Color(0xFFB69AFF), Color(0xFF65D7CC))), CircleShape), contentAlignment = Alignment.Center) {
                        Text("A", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Light)
                    }
                }
                Text("سلام، من آوا هستم", Modifier.padding(top = 24.dp), color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text(
                    "می‌توانیم فارسی صحبت کنیم، فایل‌هایت را بررسی کنیم و با هم جست‌وجو کنیم.",
                    Modifier.padding(top = 10.dp, bottom = 22.dp),
                    color = Color(0xFFB6B9CA), textAlign = TextAlign.Center, lineHeight = 24.sp
                )
                Button(
                    onClick = {
                        scope.launch {
                            signingIn = true
                            authStatus = GoogleAuth.signIn(activity)
                            signingIn = false
                        }
                    },
                    enabled = !signingIn
                ) {
                    Text(if (signingIn) "در حال ورود با Google…" else "ورود با حساب Google")
                }
                Text(
                    authStatus,
                    Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                    color = Color(0xFFB7A1FF), fontSize = 12.sp, textAlign = TextAlign.Center
                )
                Button(
                    onClick = {
                        scope.launch {
                            checkingServer = true
                            serverStatus = AvaApi.checkHealth()
                            checkingServer = false
                        }
                    },
                    enabled = !checkingServer
                ) {
                    Text(if (checkingServer) "در حال بررسی…" else "بررسی اتصال سرور")
                }
                Text(
                    serverStatus,
                    Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
                    color = Color(0xFF79D9D0),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                if (sentText.isNotBlank()) {
                    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF24243A))) {
                        Text(sentText, Modifier.fillMaxWidth().padding(16.dp), color = Color.White, textAlign = TextAlign.End)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("گفت‌وگوی صوتی", Icons.Default.Mic, Modifier.weight(1f))
                    ActionTile("گفت‌وگوی تصویری", Icons.Default.VideoCall, Modifier.weight(1f))
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                Text("نسخه آغازین — سرویس‌های هوشمند هنوز متصل نشده‌اند", Modifier.padding(top = 14.dp, bottom = 4.dp), color = Color(0xFF777D93), fontSize = 10.sp)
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
