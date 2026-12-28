package ai.ava.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun AnamAvatarPanel(activity: ComponentActivity) {
    var status by remember { mutableStateOf("برای گفت‌وگوی تصویری با آوا، اتصال را شروع کن.") }
    var sessionToken by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val scope = rememberCoroutineScope()

    fun requestSession() {
        scope.launch {
            loading = true
            status = "در حال دریافت نشست امن از Anam…"
            try {
                sessionToken = AvaApi.createAnamSessionToken()
                status = "توکن موقت دریافت شد؛ در حال راه‌اندازی آواتار…"
            } catch (error: Exception) {
                status = error.localizedMessage ?: "اتصال به Anam ناموفق بود."
            } finally {
                loading = false
            }
        }
    }

    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) requestSession()
        else status = "برای گفت‌وگوی زنده، اجازه استفاده از میکروفون لازم است."
    }

    LaunchedEffect(sessionToken, webView) {
        val token = sessionToken
        val view = webView
        if (token != null && view != null) {
            view.evaluateJavascript("window.startAvaAnam(${JSONObject.quote(token)})", null)
        }
    }

    Card(
        Modifier.fillMaxWidth().padding(top = 18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1E2D)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("آواتار زنده آوا", color = Color.White, fontSize = 18.sp)
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(230.dp),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onPermissionRequest(request: PermissionRequest) {
                                val allowedOrigin = android.net.Uri.parse(BuildConfig.AVA_API_BASE_URL).host
                                val originMatches = request.origin.scheme == "https" &&
                                    request.origin.host == allowedOrigin
                                val hasMicPermission = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                val audioOnly = request.resources.all {
                                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                                }
                                if (originMatches && hasMicPermission && audioOnly) {
                                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                } else {
                                    request.deny()
                                }
                            }
                        }
                        loadDataWithBaseURL(
                            BuildConfig.AVA_API_BASE_URL,
                            AVATAR_HTML,
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                },
                update = { webView = it }
            )
            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(
                            activity, Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        requestSession()
                    } else {
                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (loading) "در حال اتصال…" else "شروع گفت‌وگوی تصویری")
            }
            Button(
                onClick = {
                    webView?.evaluateJavascript("window.stopAvaAnam && window.stopAvaAnam()", null)
                    sessionToken = null
                    status = "گفت‌وگوی تصویری پایان یافت."
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("پایان گفت‌وگو")
            }
            Text(status, color = Color(0xFF79D9D0), fontSize = 12.sp)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.evaluateJavascript("window.stopAvaAnam && window.stopAvaAnam()", null)
            webView?.destroy()
            webView = null
        }
    }
}

private val AVATAR_HTML = """
<!doctype html>
<html lang="fa">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
html,body{margin:0;width:100%;height:100%;background:#101321;color:#fff;font-family:sans-serif}
main{height:100%;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:8px}
video{width:100%;height:100%;max-height:230px;object-fit:cover;background:#171a2b;border-radius:14px}
#state{font-size:12px;color:#b7a1ff;text-align:center;padding:4px}
</style>
</head>
<body>
<main>
<video id="avatar-video" autoplay playsinline></video>
<div id="state">آواتار آماده اتصال است.</div>
</main>
<script>
window.pendingAvaToken = null;
window.startAvaAnam = function(token) {
  if (!window.createAvaAnamClient) {
    window.pendingAvaToken = token;
    document.getElementById('state').textContent = 'در حال آماده‌سازی ارتباط…';
    return;
  }
  return window.createAvaAnamClient(token);
};
window.stopAvaAnam = async function() {
  if (window.avaAnamClient) {
    try { await window.avaAnamClient.stopStreaming(); } catch (_) {}
    window.avaAnamClient = null;
  }
  document.getElementById('state').textContent = 'گفت‌وگو پایان یافت.';
};
</script>
<script type="module">
import { createClient, AnamEvent } from 'https://esm.sh/@anam-ai/js-sdk@latest';
window.createAvaAnamClient = async function(token) {
  const state = document.getElementById('state');
  state.textContent = 'در حال برقراری ارتباط زنده…';
  try {
    if (window.avaAnamClient) await window.avaAnamClient.stopStreaming();
    const client = createClient(token);
    window.avaAnamClient = client;
    client.addListener(AnamEvent.CONNECTION_ESTABLISHED, () => {
      state.textContent = 'متصل شدی؛ با آوا صحبت کن.';
    });
    client.addListener(AnamEvent.CONNECTION_CLOSED, () => {
      state.textContent = 'ارتباط پایان یافت.';
      window.avaAnamClient = null;
    });
    await client.streamToVideoElement('avatar-video');
  } catch (error) {
    state.textContent = 'خطا در اتصال: ' + (error?.message || 'خطای ناشناخته');
  }
};
if (window.pendingAvaToken) {
  const token = window.pendingAvaToken;
  window.pendingAvaToken = null;
  window.createAvaAnamClient(token);
}
</script>
</body>
</html>
""".trimIndent()
