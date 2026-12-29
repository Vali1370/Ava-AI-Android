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
    var isConnecting by remember { mutableStateOf(false) }
    var isConnected by remember { mutableStateOf(false) }
    var requestGeneration by remember { mutableStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val scope = rememberCoroutineScope()

    fun requestSession() {
        // Never ask Anam for another token while this screen already owns a session attempt.
        if (isConnecting || isConnected) return

        requestGeneration += 1
        val generation = requestGeneration
        isConnecting = true
        status = "در حال دریافت نشست امن از Anam…"

        scope.launch {
            try {
                val token = AvaApi.createAnamSessionToken()
                // A Stop tap may have cancelled this request while the server was responding.
                if (generation == requestGeneration) {
                    sessionToken = token
                    status = "توکن موقت دریافت شد؛ در حال راه‌اندازی تصویر و صدا…"
                }
            } catch (error: Exception) {
                if (generation == requestGeneration) {
                    sessionToken = null
                    isConnecting = false
                    isConnected = false
                    status = error.localizedMessage ?: "اتصال به Anam ناموفق بود."
                }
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
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun reportStatus(message: String, state: String) {
                                activity.runOnUiThread {
                                    status = message.take(180)
                                    when (state) {
                                        "connected" -> {
                                            isConnecting = false
                                            isConnected = true
                                        }
                                        "error", "closed" -> {
                                            isConnecting = false
                                            isConnected = false
                                            sessionToken = null
                                        }
                                    }
                                }
                            }

                            @JavascriptInterface
                            fun destroyWebView() {
                                activity.runOnUiThread {
                                    val current = webView
                                    webView = null
                                    current?.stopLoading()
                                    current?.destroy()
                                }
                            }
                        }, "AvaAndroid")
                        setBackgroundColor(android.graphics.Color.rgb(16, 19, 33))
                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onPermissionRequest(request: PermissionRequest) {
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

                                    if (originMatches && hasMicPermission && audioRequested) {
                                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                        status = "مجوز میکروفون WebView تأیید شد؛ در حال اتصال…"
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
                enabled = !isConnecting && !isConnected,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when {
                        isConnecting -> "در حال اتصال…"
                        isConnected -> "آوا متصل است"
                        else -> "شروع گفت‌وگوی تصویری"
                    }
                )
            }

            Button(
                onClick = {
                    requestGeneration += 1
                    sessionToken = null
                    isConnecting = true
                    isConnected = false
                    status = "در حال پایان دادن به نشست آوا…"
                    webView?.evaluateJavascript(
                        "window.stopAvaAnam ? window.stopAvaAnam(false) : window.AvaAndroid.reportStatus('گفت‌وگو پایان یافت.','closed')",
                        null
                    )
                },
                enabled = isConnecting || isConnected,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("پایان گفت‌وگو")
            }
            Text(status, color = Color(0xFF79D9D0), fontSize = 12.sp)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val oldView = webView
            if (oldView != null) {
                oldView.evaluateJavascript(
                    "window.stopAvaAnam ? window.stopAvaAnam(true) : window.AvaAndroid.destroyWebView()",
                    null
                )
            }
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
main{height:100%;width:100%;box-sizing:border-box;display:flex;align-items:stretch;justify-content:stretch;padding:2px}
#avatar-video{display:block;width:100%;height:100%;min-width:0;min-height:0;object-fit:contain;background:#080a12;border-radius:14px}
#state{position:absolute;left:8px;right:8px;bottom:8px;font-size:12px;line-height:1.4;color:#b7a1ff;text-align:center;padding:3px;overflow-wrap:anywhere;pointer-events:none;text-shadow:0 1px 3px #000}
</style>
</head>
<body>
<main>
<video id="avatar-video" autoplay playsinline></video>
<div id="state">آواتار آماده اتصال است.</div>
</main>
<script type="module">
const state = document.getElementById('state');
const video = document.getElementById('avatar-video');

function setStatus(message, connectionState) {
  state.textContent = message;
  try {
    if (window.AvaAndroid && typeof window.AvaAndroid.reportStatus === 'function') {
      window.AvaAndroid.reportStatus(message, connectionState || 'connecting');
    }
  } catch (_) {}
}

window.addEventListener('error', function(event) {
  setStatus('خطای بارگذاری آواتار: ' + (event.message || 'خطای JavaScript'), 'error');
});
window.addEventListener('unhandledrejection', function(event) {
  const reason = event.reason;
  setStatus('خطای ارتباط زنده: ' + (reason && reason.message ? reason.message : String(reason || 'نامشخص')), 'error');
});

video.addEventListener('loadedmetadata', function() {
  setStatus('مشخصات ویدئوی آوا دریافت شد: ' + video.videoWidth + '×' + video.videoHeight, 'connecting');
});
video.addEventListener('playing', function() {
  setStatus('پخش مستقیم تصویر و صدای آوا آغاز شد.', 'connected');
});
video.addEventListener('waiting', function() {
  setStatus('اتصال برقرار است؛ منتظر فریم بعدی تصویر هستیم…', 'connecting');
});
video.addEventListener('error', function() {
  setStatus('خطای پخش ویدئو (کد ' + (video.error ? video.error.code : 'نامشخص') + ').', 'error');
});

window.pendingAvaToken = null;
let avaAttemptId = 0;
let activeAvaClient = null;
let avaStartPromise = null;
let avaStopPromise = null;

window.startAvaAnam = async function(token) {
  if (avaStopPromise) {
    try { await avaStopPromise; } catch (_) {}
  }
  if (avaStartPromise || activeAvaClient) return;

  const attempt = ++avaAttemptId;
  if (!window.createAvaAnamClient) {
    window.pendingAvaToken = token;
    setStatus('در حال بارگذاری SDK آواتار…', 'connecting');
    return;
  }

  avaStartPromise = (async function() {
    try {
      await window.createAvaAnamClient(token, attempt);
    } catch (error) {
      if (attempt === avaAttemptId) {
        setStatus('خطا در اتصال آواتار: ' +
          (error && error.message ? error.message : 'خطای ناشناخته'), 'error');
      }
    }
  })();

  try {
    await avaStartPromise;
  } finally {
    avaStartPromise = null;
  }
};

window.stopAvaAnam = async function(releaseWebView) {
  if (avaStopPromise) return avaStopPromise;

  // Invalidate pending work immediately so late connection events cannot revive the UI.
  ++avaAttemptId;
  window.pendingAvaToken = null;
  const client = activeAvaClient;
  activeAvaClient = null;

  avaStopPromise = (async function() {
    try {
      if (client) await client.stopStreaming();
    } catch (error) {
      setStatus('هنگام بستن نشست هشدار دریافت شد: ' +
        (error && error.message ? error.message : 'نامشخص'), 'closed');
    } finally {
      video.pause();
      video.srcObject = null;
      setStatus('گفت‌وگو پایان یافت و نشست آزاد شد.', 'closed');
      if (releaseWebView && window.AvaAndroid && window.AvaAndroid.destroyWebView) {
        window.AvaAndroid.destroyWebView();
      }
    }
  })();

  try {
    await avaStopPromise;
  } finally {
    avaStopPromise = null;
  }
};


import { createClient, AnamEvent } from 'https://esm.sh/@anam-ai/js-sdk@4.31.0';

window.createAvaAnamClient = async function(token, attempt) {
  setStatus('در حال برقراری ارتباط تصویری و صوتی…', 'connecting');

  let client = null;
  try {
    client = createClient(token, {
      rtcConfiguration: { iceTransportPolicy: 'relay' }
    });

    // Keep exactly one live client reference. All events are fenced by attempt + identity.
    if (attempt !== avaAttemptId) {
      await client.stopStreaming();
      return;
    }
    activeAvaClient = client;

    client.addListener(AnamEvent.CONNECTION_ESTABLISHED, function() {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      setStatus('ارتباط آوا برقرار شد؛ می‌توانی صحبت کنی.', 'connected');
    });
    client.addListener(AnamEvent.VIDEO_STREAM_STARTED, function(stream) {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      const tracks = stream && stream.getVideoTracks ? stream.getVideoTracks() : [];
      const trackInfo = tracks.map(function(track) {
        return track.readyState + (track.enabled ? '/enabled' : '/disabled') +
          (track.muted ? '/muted' : '');
      }).join(', ') || 'none';

      // Explicitly attach the incoming remote stream as a WebView fallback.
      // The SDK normally performs this itself; setting srcObject again is safe.
      if (stream && video.srcObject !== stream) video.srcObject = stream;
      video.autoplay = true;
      video.playsInline = true;
      video.setAttribute('playsinline', '');
      video.setAttribute('webkit-playsinline', '');

      setStatus('ترک تصویر دریافت شد: ' + tracks.length + ' (' + trackInfo + ')؛ آماده پخش…', 'connecting');
      video.play().then(function() {
        if (attempt === avaAttemptId && activeAvaClient === client) {
          setStatus('جریان تصویر به پخش‌کننده متصل شد؛ منتظر فریم اول…', 'connecting');
        }
      }).catch(function(error) {
        if (attempt === avaAttemptId && activeAvaClient === client) {
          setStatus('پخش ویدئو رد شد: ' + (error && error.message ? error.message : 'نامشخص'), 'error');
        }
      });

      tracks.forEach(function(track) {
        track.addEventListener('unmute', function() {
          if (attempt === avaAttemptId && activeAvaClient === client) {
            setStatus('ترک تصویر فعال شد؛ در حال دریافت فریم…', 'connecting');
            video.play().catch(function() {});
          }
        });
        track.addEventListener('ended', function() {
          if (attempt === avaAttemptId && activeAvaClient === client) {
            setStatus('ترک تصویر از سمت سرور پایان یافت.', 'error');
          }
        });
      });
    });
    client.addListener(AnamEvent.AUDIO_STREAM_STARTED, function() {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      setStatus('جریان صوتی آوا دریافت شد.', 'connected');
    });
    client.addListener(AnamEvent.VIDEO_PLAY_STARTED, function() {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      setStatus('پخش تصویر آوا آغاز شد.', 'connected');
    });
    client.addListener(AnamEvent.CONNECTION_CLOSED, function(reason, details) {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      activeAvaClient = null;
      video.pause();
      video.srcObject = null;
      setStatus('ارتباط پایان یافت: ' + (details || reason || 'بدون توضیح'), 'closed');
    });

    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      throw new Error('مرورگر داخلی امکان دسترسی به میکروفون را ارائه نمی‌کند.');
    }

    video.muted = false;
    video.volume = 1;
    setStatus('درخواست اتصال WebRTC و فعال‌سازی میکروفون…', 'connecting');

    await client.streamToVideoElement('avatar-video');

    // Stop may have been pressed while WebRTC signaling was in progress.
    if (attempt !== avaAttemptId || activeAvaClient !== client) {
      try { await client.stopStreaming(); } catch (_) {}
      return;
    }

    video.muted = false;
    video.volume = 1;
    if (video.paused) await video.play();

    if (attempt !== avaAttemptId || activeAvaClient !== client) {
      try { await client.stopStreaming(); } catch (_) {}
      return;
    }

    client.sendDataMessage(JSON.stringify({
      message_type: 'persona_config',
      data: { languageCode: 'fa' }
    }));
    client.addContext(
      'The user speaks Persian (Farsi). Understand Persian speech and respond naturally in Persian. Use English only when the user explicitly asks for it.'
    );
    setStatus('جریان آواتار آماده است؛ منتظر برقراری کامل ارتباط هستیم…', 'connecting');
  } catch (error) {
    if (activeAvaClient === client) activeAvaClient = null;
    try {
      if (client) await client.stopStreaming();
    } catch (_) {}
    if (attempt === avaAttemptId) {
      setStatus('خطا در اتصال آواتار: ' +
        (error && error.message ? error.message : 'خطای ناشناخته'), 'error');
    }
  }
};

if (window.pendingAvaToken) {
  const token = window.pendingAvaToken;
  window.pendingAvaToken = null;
  window.startAvaAnam(token);
}
</script>
</body>
</html>
""".trimIndent()
