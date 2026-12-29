package ai.ava.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import java.util.concurrent.atomic.AtomicLong
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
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
                    val latestFrameSequence = AtomicLong(0L)
                    val nativeFrameView = ImageView(context).apply {
                        setBackgroundColor(android.graphics.Color.rgb(8, 10, 18))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = "تصویر زنده آوا"
                    }
                    val avatarWebView = WebView(context).apply {
                        // Keep WebView on its default layer type. Forcing LAYER_TYPE_HARDWARE
                        // can cause decoded HTML video to render black on affected Android WebView builds.
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun reportStatus(message: String, state: String) {
                                activity.runOnUiThread {
                                    status = message.take(320)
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
                            fun showAvatarFrame(jpegBase64: String, sequence: Long) {
                                // Drop stale frames before and after decoding so a busy UI
                                // thread never builds a queue of old images behind live audio.
                                if (jpegBase64.length > 250_000) return
                                if (sequence <= latestFrameSequence.get()) return
                                latestFrameSequence.set(sequence)
                                try {
                                    val bytes = Base64.decode(jpegBase64, Base64.DEFAULT)
                                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
                                    activity.runOnUiThread {
                                        if (sequence == latestFrameSequence.get()) {
                                            nativeFrameView.setImageBitmap(bitmap)
                                        } else {
                                            bitmap.recycle()
                                        }
                                    }
                                } catch (_: Exception) {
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
                    FrameLayout(context).apply {
                        addView(
                            avatarWebView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                        addView(
                            nativeFrameView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                },
                update = { container ->
                    webView = (container as? FrameLayout)?.getChildAt(0) as? WebView
                }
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
main{position:relative;height:100%;width:100%;box-sizing:border-box;display:block;overflow:hidden;padding:2px}
#avatar-video{position:absolute;inset:0;width:100%;height:100%;object-fit:contain;opacity:0;pointer-events:none}
#avatar-display{position:absolute;inset:0;display:block;width:100%;height:100%;object-fit:contain;background:#080a12;border:0;border-radius:14px}
#state{position:absolute;left:8px;right:8px;bottom:8px;z-index:2;font-size:12px;line-height:1.4;color:#b7a1ff;text-align:center;padding:3px;overflow-wrap:anywhere;pointer-events:none;text-shadow:0 1px 3px #000}
</style>
</head>
<body>
<main>
<video id="avatar-video" autoplay playsinline></video>
<canvas id="avatar-display"></canvas>
<div id="state">آواتار آماده اتصال است.</div>
</main>
<script type="module">
const state = document.getElementById('state');
const video = document.getElementById('avatar-video');
const displayCanvas = document.getElementById('avatar-display');
const displayContext = displayCanvas.getContext('2d', { alpha: false });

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
  // Wait until the SDK has attached the remote MediaStream before nudging playback.
  if (video.paused) {
    video.play().catch(function(error) {
      setStatus('پخش ویدئو هنوز مجاز نشد: ' + (error && error.name ? error.name : 'خطا'), 'connecting');
    });
  }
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
let avaPeerConnection = null;
let avaDiagnosticsTimer = null;
let avaPresentedFrames = 0;
let avaLastFrameMediaTime = -1;
let avaFrameCallbackActive = false;
let avaPixelSample = 'not-sampled';
let avaLastNativeFrameAt = 0;
let avaLastPixelSampleAt = 0;
let avaNativeFrameSequence = 0;
let avaSpeechState = 'منتظر گفتار';
let avaLastUserTranscript = '';

// Observe the SDK-created peer connection without replacing its media streams.
function installAvaPeerDiagnostics() {
  const proto = window.RTCPeerConnection && window.RTCPeerConnection.prototype;
  if (!proto || proto.__avaDiagnosticsInstalled) return;
  proto.__avaDiagnosticsInstalled = true;
  const original = proto.addTransceiver;
  if (typeof original !== 'function') return;
  proto.addTransceiver = function() {
    avaPeerConnection = this;
    return original.apply(this, arguments);
  };
}

function startAvaDiagnostics() {
  if (avaDiagnosticsTimer) clearInterval(avaDiagnosticsTimer);
  avaPresentedFrames = 0;
  avaLastFrameMediaTime = -1;
  avaPixelSample = 'not-sampled';
  if (!avaFrameCallbackActive && typeof video.requestVideoFrameCallback === 'function') {
    avaFrameCallbackActive = true;
    const observeFrame = function(_now, metadata) {
      avaPresentedFrames += 1;
      avaLastFrameMediaTime = metadata && typeof metadata.mediaTime === 'number'
        ? metadata.mediaTime : avaLastFrameMediaTime;
      try {
        if (displayContext && video.videoWidth > 0 && video.videoHeight > 0) {
          // Mirror at up to 15 fps. Draw/encode only when a native frame is due,
          // rather than doing canvas work for every decoded WebRTC frame.
          const now = performance.now();
          if (now - avaLastNativeFrameAt >= 66 &&
              window.AvaAndroid &&
              typeof window.AvaAndroid.showAvatarFrame === 'function') {
            avaLastNativeFrameAt = now;
            if (displayCanvas.width !== 384 || displayCanvas.height !== 256) {
              displayCanvas.width = 384;
              displayCanvas.height = 256;
            }
            displayContext.drawImage(video, 0, 0, displayCanvas.width, displayCanvas.height);
            try {
              const jpeg = displayCanvas.toDataURL('image/jpeg', 0.50);
              window.AvaAndroid.showAvatarFrame(
                jpeg.substring(jpeg.indexOf(',') + 1),
                ++avaNativeFrameSequence
              );
            } catch (_) {}
            // Pixel diagnostics are sampled occasionally, not on every frame.
            if (now - avaLastPixelSampleAt >= 2000) {
              avaLastPixelSampleAt = now;
              try {
                const sampleCanvas = document.createElement('canvas');
                sampleCanvas.width = 8;
                sampleCanvas.height = 8;
                const ctx = sampleCanvas.getContext('2d', { willReadFrequently: true });
                if (ctx) {
                  ctx.drawImage(displayCanvas, 0, 0, 8, 8);
                  const pixels = ctx.getImageData(0, 0, 8, 8).data;
                  let total = 0;
                  for (let i = 0; i < pixels.length; i += 4) {
                    total += pixels[i] + pixels[i + 1] + pixels[i + 2];
                  }
                  avaPixelSample = 'rgb-mean=' + Math.round(total / (8 * 8 * 3));
                }
              } catch (_) {}
            }
          }
        }
      } catch (error) {
        avaPixelSample = 'sample-error=' + (error && error.name ? error.name : 'unknown');
      }
      if (avaFrameCallbackActive && typeof video.requestVideoFrameCallback === 'function') {
        video.requestVideoFrameCallback(observeFrame);
      }
    };
    video.requestVideoFrameCallback(observeFrame);
  }
  let ticks = 0;
  avaDiagnosticsTimer = setInterval(async function() {
    ticks += 1;
    const tracks = video.srcObject && video.srcObject.getTracks
      ? video.srcObject.getTracks() : [];
    let inboundVideo = null;
    let inboundAudio = null;
    let pcInfo = 'peer-connection-not-captured';
    try {
      if (avaPeerConnection) {
        pcInfo = 'pc=' + avaPeerConnection.connectionState +
          ', ice=' + avaPeerConnection.iceConnectionState +
          ', signaling=' + avaPeerConnection.signalingState;
        const stats = await avaPeerConnection.getStats();
        stats.forEach(function(report) {
          if (report.type === 'inbound-rtp' && report.kind === 'video') {
            inboundVideo = {
              bytes: report.bytesReceived || 0,
              packets: report.packetsReceived || 0,
              frames: report.framesReceived || 0,
              decoded: report.framesDecoded || 0,
              lost: report.packetsLost || 0
            };
          }
          if (report.type === 'inbound-rtp' && report.kind === 'audio') {
            inboundAudio = {
              bytes: report.bytesReceived || 0,
              packets: report.packetsReceived || 0,
              lost: report.packetsLost || 0
            };
          }
        });
      }
    } catch (error) {
      pcInfo += ', stats-error=' + (error && error.name ? error.name : 'unknown');
    }
    const trackInfo = tracks.map(function(track) {
      return track.kind + ':' + track.readyState +
        (track.muted ? ':muted' : '') + (track.enabled ? ':enabled' : ':disabled');
    }).join(', ') || 'track-not-attached-yet';
    const videoInfo = video.videoWidth + 'x' + video.videoHeight +
      ', readyState=' + video.readyState + ', paused=' + video.paused;
    const videoStats = inboundVideo
      ? 'video=' + inboundVideo.bytes + 'B/' + inboundVideo.packets + 'pkts/' +
        inboundVideo.frames + 'frames/' + inboundVideo.decoded + 'decoded/' +
        inboundVideo.lost + 'lost'
      : 'video-rtp=none';
    const audioStats = inboundAudio
      ? 'audio=' + inboundAudio.bytes + 'B/' + inboundAudio.packets + 'pkts/' +
        inboundAudio.lost + 'lost'
      : 'audio-rtp=none';
    setStatus('WebRTC: ' + pcInfo + '؛ ' + trackInfo + '؛ ' +
      videoInfo + '؛ ' + videoStats + '؛ ' + audioStats +
      '؛ گفتار=' + avaSpeechState + '؛ متن=' + (avaLastUserTranscript || 'هنوز دریافت نشده').slice(-90) +
      '؛ presented=' + avaPresentedFrames + '؛ ' + avaPixelSample,
      inboundVideo && inboundVideo.decoded > 0 ? 'connected' : 'connecting');
    if (ticks >= 12 && avaDiagnosticsTimer) {
      clearInterval(avaDiagnosticsTimer);
      avaDiagnosticsTimer = null;
    }
  }, 2000);
}

function stopAvaDiagnostics() {
  if (avaDiagnosticsTimer) clearInterval(avaDiagnosticsTimer);
  avaDiagnosticsTimer = null;
  avaFrameCallbackActive = false;
}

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
      stopAvaDiagnostics();
      avaPeerConnection = null;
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
    // Use the SDK/browser default ICE policy. Relay-only can suppress usable
    // direct candidates on some mobile networks and is not used by the reference player.
    installAvaPeerDiagnostics();
    client = createClient(token);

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
    // Server-side VAD events confirm whether microphone audio reaches Anam.
    client.addListener(AnamEvent.USER_SPEECH_STARTED, function() {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      avaSpeechState = 'صدای کاربر دریافت شد';
    });
    client.addListener(AnamEvent.USER_SPEECH_ENDED, function() {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      avaSpeechState = 'در حال تشخیص گفتار';
    });
    // The SDK streams recognized user text in chunks; show it locally for diagnosis.
    client.addListener(AnamEvent.MESSAGE_STREAM_EVENT_RECEIVED, function(event) {
      if (attempt !== avaAttemptId || activeAvaClient !== client || !event) return;
      if (event.role === 'user') {
        if (event.contentIndex === 0) avaLastUserTranscript = '';
        avaLastUserTranscript = (avaLastUserTranscript + (event.content || '')).slice(-180);
        avaSpeechState = 'متن گفتار دریافت شد';
      }
    });
    client.addListener(AnamEvent.VIDEO_STREAM_STARTED, function(stream) {
      if (attempt !== avaAttemptId || activeAvaClient !== client) return;
      startAvaDiagnostics();
      const tracks = stream && stream.getVideoTracks ? stream.getVideoTracks() : [];
      const info = tracks.map(function(track) {
        return 'state=' + track.readyState + ',enabled=' + track.enabled +
          ',muted=' + track.muted;
      }).join(' | ') || 'هیچ ترک ویدئویی در پارامتر رویداد نیست';
      setStatus('رویداد تصویر Anam دریافت شد؛ ' + info +
        '؛ videoWidth=' + video.videoWidth + ', videoHeight=' + video.videoHeight, 'connecting');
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
      stopAvaDiagnostics();
      avaPeerConnection = null;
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
    // streamToVideoElement resolves after starting signalling, not after the
    // remote media tracks arrive. Start diagnostics now, not only on VIDEO_STREAM_STARTED.
    startAvaDiagnostics();

    // Stop may have been pressed while WebRTC signaling was in progress.
    if (attempt !== avaAttemptId || activeAvaClient !== client) {
      try { await client.stopStreaming(); } catch (_) {}
      return;
    }

    video.muted = false;
    video.volume = 1;
    // The SDK attaches srcObject on its internal ontrack handler. Do not call
    // play() immediately here: Android WebView can race the pending stream load.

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
