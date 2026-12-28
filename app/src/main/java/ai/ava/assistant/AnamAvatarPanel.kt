package ai.ava.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.View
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
                status = "توکن موقت دریافت شد؛ در حال راه‌اندازی تصویر و صدای آوا…"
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
                modifier = Modifier.fillMaxWidth().height(350.dp),
                factory = { context ->
                    WebView(context).apply {
                        // Keep WebRTC video on the hardware-accelerated WebView compositor.
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun reportStatus(message: String) {
                                activity.runOnUiThread {
                                    status = message.take(180)
                                }
                            }
                        }, "AvaAndroid")
                        setBackgroundColor(android.graphics.Color.rgb(16, 19, 33))
                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onPermissionRequest(request: PermissionRequest) {
                                // WebView requires grant()/deny() to be called on the UI thread.
                                activity.runOnUiThread {
                                    val allowedOrigin = android.net.Uri.parse(BuildConfig.AVA_API_BASE_URL).host
                                    val originMatches = request.origin.scheme == "https" &&
                                        !allowedOrigin.isNullOrBlank() &&
                                        request.origin.host.equals(allowedOrigin, ignoreCase = true)
                                    val hasMicPermission = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    val audioRequested = request.resources.contains(
                                        PermissionRequest.RESOURCE_AUDIO_CAPTURE
                                    )

                                    status = "درخواست میکروفون WebView دریافت شد؛ مبدأ: ${request.origin}"
                                    if (originMatches && hasMicPermission && audioRequested) {
                                        // Grant only microphone capture, never camera or other resources.
                                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                        status = "مجوز میکروفون WebView تأیید شد؛ در حال فعال‌سازی صدای ورودی…"
                                    } else {
                                        request.deny()
                                        status = when {
                                            !originMatches -> "مبدأ درخواست میکروفون تأیید نشد: ${request.origin}"
                                            !hasMicPermission -> "مجوز میکروفون اندروید در دسترس نیست."
                                            else -> "درخواست WebView شامل دسترسی میکروفون نبود."
                                        }
                                    }
                                }
                            }

                            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                                activity.runOnUiThread {
                                    status = "درخواست دسترسی میکروفون لغو شد."
                                }
                            }

                            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                    status = "خطای JavaScript آواتار: ${message.message().take(140)}"
                                }
                                return true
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
<html lang="fa" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
html,body{margin:0;width:100%;height:100%;background:#101321;color:#fff;font-family:sans-serif;overflow:hidden}
main{height:100%;width:100%;box-sizing:border-box;display:flex;flex-direction:column;align-items:stretch;justify-content:stretch;gap:6px;padding:2px}
canvas{display:block;flex:1 1 auto;width:100%;height:100%;min-height:0;max-height:none;aspect-ratio:3/2;object-fit:contain;background:#080a12;border-radius:14px} video{position:absolute;left:-10000px;top:0;width:2px;height:2px;opacity:0;pointer-events:none}
#state{font-size:12px;line-height:1.4;color:#b7a1ff;text-align:center;padding:3px;max-width:100%;overflow-wrap:anywhere}
</style>
</head>
<body>
<main>
<canvas id="avatar-canvas" aria-label="تصویر زنده آوا"></canvas>
<video id="avatar-video" autoplay playsinline muted></video>
<div id="state">آواتار آماده اتصال است.</div>
</main>
<script>
const state = document.getElementById('state');
const video = document.getElementById('avatar-video');
const canvas = document.getElementById('avatar-canvas');
const canvasContext = canvas.getContext('2d', { alpha: false, desynchronized: true });
let renderFrame = 0;
let lastCanvasReport = 0;
let canvasDrawCount = 0;
function renderAvatarFrame(now) {
  if (video.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA && video.videoWidth > 0 && video.videoHeight > 0) {
    if (canvas.width !== video.videoWidth || canvas.height !== video.videoHeight) {
      canvas.width = video.videoWidth;
      canvas.height = video.videoHeight;
    }
    try {
      canvasContext.drawImage(video, 0, 0, canvas.width, canvas.height);
      canvasDrawCount++;
      if (canvasDrawCount === 1) {
        setStatus('اولین رسم موفق روی Canvas: ' + canvas.width + '×' + canvas.height);
      } else if (now - lastCanvasReport > 5000) {
        lastCanvasReport = now;
        setStatus('Canvas فعال است؛ تعداد فریم‌های رسم‌شده: ' + canvasDrawCount + '؛ اندازه: ' + canvas.width + '×' + canvas.height);
      }
    } catch (error) {
      setStatus('خطای انتقال فریم به Canvas: ' + (error?.message || 'نامشخص'));
    }
  }
  renderFrame = requestAnimationFrame(renderAvatarFrame);
}

function setStatus(message) {
  state.textContent = message;
  try {
    if (window.AvaAndroid && typeof window.AvaAndroid.reportStatus === 'function') {
      window.AvaAndroid.reportStatus(message);
    }
  } catch (_) {}
}

window.addEventListener('error', (event) => {
  setStatus('خطای بارگذاری آواتار: ' + (event.message || 'خطای JavaScript'));
});
window.addEventListener('unhandledrejection', (event) => {
  const reason = event.reason;
  setStatus('خطای ارتباط زنده: ' + (reason?.message || String(reason || 'نامشخص')));
});
video.addEventListener('loadedmetadata', () => {
  setStatus('مشخصات ویدئو دریافت شد: ' + video.videoWidth + '×' + video.videoHeight +
    '؛ وضعیت آماده‌سازی: ' + video.readyState);
});
video.addEventListener('playing', () => {
  setStatus('عنصر ویدئو در حال پخش است: ' + video.videoWidth + '×' + video.videoHeight);
  if (!renderFrame) renderFrame = requestAnimationFrame(renderAvatarFrame);
  if (typeof video.requestVideoFrameCallback === 'function') {
    video.requestVideoFrameCallback((now, metadata) => {
      if (canvasDrawCount === 0) {
        setStatus('فریم ویدئو دریافت شد (' + metadata.width + '×' + metadata.height + ') اما هنوز روی Canvas رسم نشده است.');
      }
    });
  }
});
video.addEventListener('resize', () => {
  setStatus('ابعاد فریم تغییر کرد: ' + video.videoWidth + '×' + video.videoHeight);
});
video.addEventListener('waiting', () => {
  setStatus('اتصال برقرار است؛ دریافت فریم ویدئو کمی طول کشیده است…');
});
video.addEventListener('error', () => {
  setStatus('خطای پخش ویدئو (کد ' + (video.error?.code || 'نامشخص') + ').');
});

window.pendingAvaToken = null;
window.startAvaAnam = function(token) {
  if (!window.createAvaAnamClient) {
    window.pendingAvaToken = token;
    setStatus('در حال بارگذاری SDK آواتار…');
    return;
  }
  return window.createAvaAnamClient(token);
};
window.stopAvaAnam = async function() {
  if (window.avaAnamClient) {
    try { await window.avaAnamClient.stopStreaming(); } catch (_) {}
    window.avaAnamClient = null;
  }
  video.srcObject = null;
  if (renderFrame) cancelAnimationFrame(renderFrame);
  renderFrame = 0;
  canvasContext.clearRect(0, 0, canvas.width, canvas.height);
  setStatus('گفت‌وگو پایان یافت.');
};
</script>
<script type="module">
import { createClient, AnamEvent } from 'https://esm.sh/@anam-ai/js-sdk@4.31.0';

window.createAvaAnamClient = async function(token) {
  setStatus('در حال برقراری ارتباط تصویری…');
  try {
    if (window.avaAnamClient) await window.avaAnamClient.stopStreaming();

    // Prefer TURN relay on restrictive mobile/VPN networks where direct UDP may fail.
    const client = createClient(token, {
      rtcConfiguration: { iceTransportPolicy: 'relay' }
    });
    window.avaAnamClient = client;

    client.addListener(AnamEvent.CONNECTION_ESTABLISHED, () => {
      setStatus('ارتباط برقرار شد؛ منتظر اولین فریم تصویر هستیم…');
    });
    client.addListener(AnamEvent.VIDEO_STREAM_STARTED, (stream) => {
      const tracks = stream?.getVideoTracks?.() || [];
      const details = tracks.map((track) =>
        track.readyState + (track.enabled ? '/enabled' : '/disabled') +
        (track.muted ? '/muted' : '/unmuted')
      ).join(', ');
      setStatus('جریان ویدئو از Anam دریافت شد؛ ترک‌ها: ' + tracks.length +
        (details ? ' (' + details + ')' : ''));
    });
    client.addListener(AnamEvent.AUDIO_STREAM_STARTED, () => {
      setStatus('جریان صوتی آوا دریافت شد؛ بررسی جریان تصویر ادامه دارد…');
    });
    client.addListener(AnamEvent.VIDEO_PLAY_STARTED, () => {
      setStatus('رویداد شروع پخش ویدئو دریافت شد؛ در انتظار تأیید فریم واقعی…');
    });
    client.addListener(AnamEvent.CONNECTION_CLOSED, (reason, details) => {
      setStatus('ارتباط پایان یافت: ' + (details || reason || 'بدون توضیح'));
      window.avaAnamClient = null;
    });

    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      throw new Error('مرورگر داخلی امکان دسترسی به میکروفون را ارائه نمی‌کند.');
    }
    setStatus('درخواست فعال‌سازی میکروفون و اتصال WebRTC به Anam…');
    await client.streamToVideoElement('avatar-video');
    setStatus('درخواست اتصال ارسال شد؛ منتظر تأیید اتصال و فعال‌شدن میکروفون هستیم…');

    // Request Persian input/transcription and instruct the persona to answer in Persian.
    client.sendDataMessage(JSON.stringify({
      message_type: 'persona_config',
      data: { languageCode: 'fa' }
    }));
    client.addContext(
      'The user speaks Persian (Farsi). Understand Persian speech and respond naturally in Persian. Use English only when the user explicitly asks for it.'
    );

    try {
      await video.play();
    } catch (playError) {
      setStatus('ارتباط شروع شد اما پخش ویدئو مجاز نشد: ' + (playError?.message || 'خطای پخش'));
    }
  } catch (error) {
    setStatus('خطا در اتصال آواتار: ' + (error?.message || 'خطای ناشناخته'));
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
