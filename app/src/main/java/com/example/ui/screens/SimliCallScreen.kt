package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.data.simli.SimliApiClient
import com.example.data.simli.SimliCallMode
import com.example.data.simli.SimliComposeSession
import com.example.data.simli.SimliConfigStore
import com.example.data.simli.SimliSettings
import com.example.ui.theme.KuwaitEmerald
import com.example.ui.theme.KuwaitGold
import com.example.ui.theme.SaraBorderDark
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraDeepObsidian
import com.example.ui.theme.SaraSurfaceDark
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.TextGray
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite
import com.example.ui.viewmodel.SaraViewModel
import com.example.util.SaraSttManager
import com.example.util.SaraTtsManager
import com.example.util.SpeechRecognitionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private enum class CallPhase {
    SETUP,
    CONNECTING,
    CONNECTED
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SimliCallScreen(
    viewModel: SaraViewModel,
    onCloseCall: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val configStore = remember(context) { SimliConfigStore(context) }
    val apiClient = remember { SimliApiClient() }
    val ttsManager = remember(context) { SaraTtsManager(context) }
    val sttManager = remember(context) { SaraSttManager(context) }

    val voiceMode by viewModel.voiceMode.collectAsState()
    val sttState by sttManager.state.collectAsState()

    LaunchedEffect(voiceMode) {
        ttsManager.setVoiceMode(voiceMode)
    }

    var simliSettings by remember { mutableStateOf(configStore.load()) }
    var phase by remember {
        mutableStateOf(if (simliSettings.isReadyForCurrentMode) CallPhase.CONNECTING else CallPhase.SETUP)
    }
    var callStatusLabel by remember { mutableStateOf("جاري الاتصال بشخصية سارة...") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var isAvatarReady by remember { mutableStateOf(false) }
    var isAvatarSpeaking by remember { mutableStateOf(false) }
    var isThinking by remember { mutableStateOf(false) }
    var isAudioMuted by remember { mutableStateOf(false) }
    var showTextInput by remember { mutableStateOf(false) }
    var typedInput by remember { mutableStateOf("") }
    var lastUserCaption by remember { mutableStateOf("") }
    var lastSaraCaption by remember { mutableStateOf("") }
    var callSeconds by remember { mutableLongStateOf(0L) }

    var composeSession by remember { mutableStateOf<SimliComposeSession?>(null) }
    var autoRoomUrl by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isWebPageLoaded by remember { mutableStateOf(false) }
    var hasDispatchedSessionToWeb by remember { mutableStateOf(false) }
    var hasGreeted by remember { mutableStateOf(false) }

    fun endCallAndExit() {
        sttManager.cancelListening()
        ttsManager.stop()
        webViewRef?.evaluateJavascript("window.stopSimliSession && window.stopSimliSession();", null)
        onCloseCall()
    }

    BackHandler {
        endCallAndExit()
    }

    DisposableEffect(Unit) {
        onDispose {
            sttManager.destroy()
            ttsManager.shutdown()
            webViewRef?.apply {
                evaluateJavascript("window.stopSimliSession && window.stopSimliSession();", null)
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    // Call duration timer
    LaunchedEffect(phase) {
        if (phase == CallPhase.CONNECTED) {
            callSeconds = 0L
            while (true) {
                delay(1000L)
                callSeconds++
            }
        }
    }

    fun sendPcmToSimli(pcmBytes: ByteArray) {
        val base64 = Base64.encodeToString(pcmBytes, Base64.NO_WRAP)
        val quoted = JSONObject.quote(base64)
        mainHandler.post {
            webViewRef?.evaluateJavascript("window.sendAudioBase64 && window.sendAudioBase64($quoted);", null)
        }
    }

    fun handleUserTurn(userText: String) {
        val clean = userText.trim()
        if (clean.isBlank() || isThinking) return

        lastUserCaption = clean
        isThinking = true
        callStatusLabel = "سارة تفكّر بالرد..."
        errorMessage = null

        scope.launch {
            val replyResult = viewModel.generateCallReply(clean)
            replyResult.onSuccess { reply ->
                lastSaraCaption = reply
                callStatusLabel = "جاري تجهيز صوت وحركة سارة..."
                val pcm = withContext(Dispatchers.IO) { ttsManager.synthesizeToPcm16k(reply) }
                isThinking = false
                if (pcm != null && isAvatarReady) {
                    callStatusLabel = "سارة تتحدث الآن"
                    sendPcmToSimli(pcm)
                } else {
                    // Fallback to device speaker if TTS-to-file is unavailable on the device
                    callStatusLabel = "سارة ترد بالصوت المحلي"
                    ttsManager.speak(reply)
                }
            }.onFailure { err ->
                isThinking = false
                callStatusLabel = "متصلة مع سارة"
                errorMessage = err.localizedMessage ?: "تعذر الحصول على رد من سارة."
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && phase == CallPhase.CONNECTED && simliSettings.mode == SimliCallMode.COMPOSE) {
            sttManager.startListening { spoken -> handleUserTurn(spoken) }
        } else if (!granted) {
            errorMessage = "يرجى السماح بإذن الميكروفون للتحدث مع سارة في المكالمة."
        }
    }

    fun startVoiceTurn() {
        if (isThinking) return
        if (isAvatarSpeaking) {
            webViewRef?.evaluateJavascript("window.interruptSimli && window.interruptSimli();", null)
            isAvatarSpeaking = false
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            callStatusLabel = "سارة تسمعك الآن..."
            sttManager.startListening { spoken -> handleUserTurn(spoken) }
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Request microphone permission up front when entering a call
    LaunchedEffect(phase) {
        if (phase == CallPhase.CONNECTING) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    // Start Simli session whenever entering CONNECTING phase
    LaunchedEffect(phase, simliSettings) {
        if (phase != CallPhase.CONNECTING) return@LaunchedEffect
        errorMessage = null
        isAvatarReady = false
        isAvatarSpeaking = false
        hasDispatchedSessionToWeb = false
        hasGreeted = false
        composeSession = null
        autoRoomUrl = null
        callStatusLabel = "جاري إنشاء جلسة Simli..."

        when (simliSettings.mode) {
            SimliCallMode.COMPOSE -> {
                val res = apiClient.createComposeSession(
                    apiKey = simliSettings.apiKey,
                    faceId = simliSettings.faceId
                )
                res.onSuccess { session ->
                    composeSession = session
                    callStatusLabel = "جاري فتح بث الفيديو المباشر..."
                }.onFailure { err ->
                    errorMessage = err.localizedMessage ?: "فشل بدء جلسة Simli."
                    phase = CallPhase.SETUP
                }
            }
            SimliCallMode.AUTO_AGENT -> {
                val res = apiClient.createAutoAgentSession(
                    apiKey = simliSettings.apiKey,
                    agentId = simliSettings.agentId
                )
                res.onSuccess { session ->
                    autoRoomUrl = session.roomUrl
                    callStatusLabel = "متصلة مع وكيل Simli"
                    phase = CallPhase.CONNECTED
                }.onFailure { err ->
                    errorMessage = err.localizedMessage ?: "فشل تشغيل Simli Auto Agent."
                    phase = CallPhase.SETUP
                }
            }
        }
    }

    // Dispatch Compose WebRTC session once both WebView HTML and token are ready
    LaunchedEffect(composeSession, isWebPageLoaded, webViewRef) {
        val session = composeSession
        val wv = webViewRef
        if (session != null && isWebPageLoaded && wv != null && !hasDispatchedSessionToWeb) {
            hasDispatchedSessionToWeb = true
            val quotedToken = JSONObject.quote(session.sessionToken)
            val quotedIce = JSONObject.quote(session.iceServersJson)
            wv.evaluateJavascript("window.startSimliSession($quotedToken, $quotedIce);", null)
        }
    }

    // Warm Kuwaiti greeting as soon as avatar stream becomes ready
    LaunchedEffect(isAvatarReady) {
        if (isAvatarReady && !hasGreeted && simliSettings.mode == SimliCallMode.COMPOSE) {
            hasGreeted = true
            val greeting = "يا هلا ومسهلا! أنا سارة معاك على الخط، آمرني شلون أقدر أساعدك اليوم؟"
            lastSaraCaption = greeting
            val pcm = withContext(Dispatchers.IO) { ttsManager.synthesizeToPcm16k(greeting) }
            if (pcm != null) {
                sendPcmToSimli(pcm)
            } else if (simliSettings.handsFreeAutoListen) {
                startVoiceTurn()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SaraDeepObsidian)
    ) {
        if (phase == CallPhase.SETUP) {
            SimliSetupView(
                initialSettings = simliSettings,
                errorMessage = errorMessage,
                onSaveAndStart = { updated ->
                    configStore.save(updated)
                    simliSettings = updated
                    errorMessage = null
                    phase = CallPhase.CONNECTING
                },
                onClose = onCloseCall
            )
        } else {
            // Live Simli WebView Stage
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.parseColor("#090B14"))
                        this.settings.javaScriptEnabled = true
                        this.settings.domStorageEnabled = true
                        this.settings.mediaPlaybackRequiresUserGesture = false
                        this.settings.cacheMode = WebSettings.LOAD_NO_CACHE

                        webChromeClient = object : WebChromeClient() {
                            override fun onPermissionRequest(request: PermissionRequest?) {
                                request ?: return
                                mainHandler.post {
                                    request.grant(request.resources)
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isWebPageLoaded = true
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = false
                        }

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onStatus(status: String) {
                                    mainHandler.post {
                                        when (status) {
                                            "connecting" -> {
                                                callStatusLabel = "جاري ربط البث المرئي مع Simli..."
                                            }
                                            "ready" -> {
                                                isAvatarReady = true
                                                phase = CallPhase.CONNECTED
                                                callStatusLabel = "متصلة مع سارة"
                                            }
                                            "speaking" -> {
                                                isAvatarSpeaking = true
                                                callStatusLabel = "سارة تتحدث الآن 🔊"
                                            }
                                            "silent" -> {
                                                val wasSpeaking = isAvatarSpeaking
                                                isAvatarSpeaking = false
                                                callStatusLabel = "متصلة مع سارة"
                                                if (wasSpeaking && simliSettings.handsFreeAutoListen && !isThinking && simliSettings.mode == SimliCallMode.COMPOSE) {
                                                    scope.launch {
                                                        delay(450L)
                                                        if (!isAvatarSpeaking && !isThinking && phase == CallPhase.CONNECTED) {
                                                            startVoiceTurn()
                                                        }
                                                    }
                                                }
                                            }
                                            "stopped" -> {
                                                isAvatarReady = false
                                                isAvatarSpeaking = false
                                                callStatusLabel = "انتهى اتصال البث"
                                            }
                                        }
                                    }
                                }

                                @JavascriptInterface
                                fun onError(message: String) {
                                    mainHandler.post {
                                        errorMessage = message
                                    }
                                }

                                @JavascriptInterface
                                fun onSessionId(sessionId: String) {
                                    // Session active
                                }
                            },
                            "AndroidBridge"
                        )

                        webViewRef = this

                        if (simliSettings.mode == SimliCallMode.COMPOSE) {
                            val html = ctx.assets.open("simli_call.html").bufferedReader().use { it.readText() }
                            loadDataWithBaseURL("https://sara.local/", html, "text/html", "UTF-8", null)
                        }
                    }
                },
                update = { wv ->
                    if (simliSettings.mode == SimliCallMode.AUTO_AGENT) {
                        val url = autoRoomUrl
                        if (!url.isNullOrBlank() && wv.url != url) {
                            wv.loadUrl(url)
                        }
                    }
                }
            )

            // Top translucent gradient bar with status, timer, and settings
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xCC090B14), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isAvatarSpeaking -> KuwaitEmerald
                                        phase == CallPhase.CONNECTED -> SaraCyan
                                        else -> KuwaitGold
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "مكالمة سارة • Simli Live",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite
                            )
                            Text(
                                text = if (phase == CallPhase.CONNECTED) {
                                    "$callStatusLabel  •  ${formatDuration(callSeconds)}"
                                } else {
                                    callStatusLabel
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = SaraCyan
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = {
                                sttManager.cancelListening()
                                webViewRef?.evaluateJavascript("window.stopSimliSession && window.stopSimliSession();", null)
                                phase = CallPhase.SETUP
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x88151B2E))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "إعدادات Simli",
                                tint = KuwaitGold,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { endCallAndExit() },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x88151B2E))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق المكالمة",
                                tint = TextWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Connecting indicator in center
            if (phase == CallPhase.CONNECTING) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = SaraCyan,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = callStatusLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextWhite,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Bottom overlay: error banner, live captions, text input, and call controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xEE090B14), Color(0xFF090B14))
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xDD4C1D24))
                            .border(1.dp, Color(0xFFF43F5E), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextWhite,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { errorMessage = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = TextWhite, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Live captions in Compose mode
                if (simliSettings.mode == SimliCallMode.COMPOSE) {
                    val listeningPartial = (sttState as? SpeechRecognitionState.Listening)?.partialText.orEmpty()
                    val sttErr = (sttState as? SpeechRecognitionState.Error)?.message

                    if (listeningPartial.isNotBlank() || lastSaraCaption.isNotBlank() || !sttErr.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xAA111827))
                                .border(1.dp, SaraBorderDark, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (listeningPartial.isNotBlank()) {
                                Text(
                                    text = "أنت: $listeningPartial",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = KuwaitGold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (!sttErr.isNullOrBlank()) {
                                Text(
                                    text = sttErr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KuwaitGold
                                )
                            }
                            if (lastSaraCaption.isNotBlank()) {
                                Text(
                                    text = "سارة: $lastSaraCaption",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextWhite,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Optional keyboard input during call
                    AnimatedVisibility(visible = showTextInput) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = typedInput,
                                onValueChange = { typedInput = it },
                                placeholder = { Text("اكتب لسارة أثناء المكالمة...", color = TextGray) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = TextWhite,
                                    unfocusedTextColor = TextWhite,
                                    focusedBorderColor = SaraCyan,
                                    unfocusedBorderColor = SaraBorderDark,
                                    focusedContainerColor = SaraSurfaceDark,
                                    unfocusedContainerColor = SaraSurfaceDark
                                )
                            )
                            IconButton(
                                onClick = {
                                    if (typedInput.isNotBlank() && !isThinking) {
                                        val msg = typedInput
                                        typedInput = ""
                                        handleUserTurn(msg)
                                    }
                                },
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(SaraCyan)
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "إرسال", tint = SaraDeepObsidian)
                            }
                        }
                    }
                }

                // Call Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (simliSettings.mode == SimliCallMode.COMPOSE) {
                        // Mute avatar audio
                        IconButton(
                            onClick = {
                                isAudioMuted = !isAudioMuted
                                webViewRef?.evaluateJavascript("window.setMuted && window.setMuted($isAudioMuted);", null)
                            },
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (isAudioMuted) Color(0xFF334155) else SaraSurfaceElevated)
                                .border(1.dp, SaraBorderDark, CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isAudioMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = if (isAudioMuted) "إلغاء كتم الصوت" else "كتم الصوت",
                                tint = if (isAudioMuted) TextMuted else TextWhite
                            )
                        }

                        // Hands-free auto-listen toggle
                        IconButton(
                            onClick = {
                                val updated = simliSettings.copy(handsFreeAutoListen = !simliSettings.handsFreeAutoListen)
                                simliSettings = updated
                                configStore.save(updated)
                            },
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (simliSettings.handsFreeAutoListen) KuwaitEmerald.copy(alpha = 0.2f) else SaraSurfaceElevated)
                                .border(1.dp, if (simliSettings.handsFreeAutoListen) KuwaitEmerald else SaraBorderDark, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Hearing,
                                contentDescription = "استماع تلقائي مستمر",
                                tint = if (simliSettings.handsFreeAutoListen) KuwaitEmerald else TextMuted
                            )
                        }

                        // Primary Push/Tap-to-Talk or Interrupt Mic Button
                        val isListening = sttState is SpeechRecognitionState.Listening || sttState is SpeechRecognitionState.Ready
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isListening -> KuwaitEmerald
                                        isAvatarSpeaking -> KuwaitGold
                                        isThinking -> SaraSurfaceElevated
                                        else -> SaraCyan
                                    }
                                )
                                .clickable(enabled = !isThinking) {
                                    if (isListening) {
                                        sttManager.stopListening()
                                    } else {
                                        startVoiceTurn()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isThinking) {
                                CircularProgressIndicator(
                                    color = SaraCyan,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = when {
                                        isListening -> Icons.Default.MicOff
                                        isAvatarSpeaking -> Icons.Default.Stop
                                        else -> Icons.Default.Mic
                                    },
                                    contentDescription = if (isListening) "إيقاف الاستماع" else "تحدث مع سارة",
                                    tint = SaraDeepObsidian,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        // Toggle keyboard input during call
                        IconButton(
                            onClick = { showTextInput = !showTextInput },
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (showTextInput) SaraCyan.copy(alpha = 0.2f) else SaraSurfaceElevated)
                                .border(1.dp, if (showTextInput) SaraCyan else SaraBorderDark, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Keyboard,
                                contentDescription = "كتابة رسالة أثناء المكالمة",
                                tint = if (showTextInput) SaraCyan else TextWhite
                            )
                        }
                    }

                    // Hangup Button
                    IconButton(
                        onClick = { endCallAndExit() },
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE11D48))
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "إنهاء المكالمة",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimliSetupView(
    initialSettings: SimliSettings,
    errorMessage: String?,
    onSaveAndStart: (SimliSettings) -> Unit,
    onClose: () -> Unit
) {
    var apiKey by remember(initialSettings) { mutableStateOf(initialSettings.apiKey) }
    var faceId by remember(initialSettings) { mutableStateOf(initialSettings.faceId) }
    var agentId by remember(initialSettings) { mutableStateOf(initialSettings.agentId) }
    var mode by remember(initialSettings) { mutableStateOf(initialSettings.mode) }
    var handsFree by remember(initialSettings) { mutableStateOf(initialSettings.handsFreeAutoListen) }
    var showApiKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(KuwaitEmerald.copy(alpha = 0.2f))
                        .border(1.5.dp, KuwaitEmerald, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoCall,
                        contentDescription = null,
                        tint = KuwaitEmerald,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "إعداد مكالمة سارة (Simli)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextWhite
                    )
                    Text(
                        text = "اتصال مباشر بالصوت والفيديو لشخصية سارة",
                        style = MaterialTheme.typography.labelSmall,
                        color = SaraCyan
                    )
                }
            }

            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = TextGray)
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF4C1D24))
                    .border(1.dp, Color(0xFFF43F5E), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextWhite
                )
            }
        }

        // Mode Selection
        Text(
            text = "وضع الاتصال",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = KuwaitGold
        )

        SimliCallMode.entries.forEach { option ->
            val selected = mode == option
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) SaraSurfaceElevated else SaraSurfaceDark)
                    .border(1.5.dp, if (selected) SaraCyan else SaraBorderDark, RoundedCornerShape(14.dp))
                    .clickable { mode = option }
                    .padding(12.dp)
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) SaraCyan else TextWhite
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = option.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextGray
                )
            }
        }

        // Simli API Key
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("Simli API Key") },
            placeholder = { Text("ألصق مفتاح Simli API هنا (يُحفظ على جهازك فقط)") },
            singleLine = true,
            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showApiKey = !showApiKey }) {
                    Icon(
                        imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (showApiKey) "إخفاء المفتاح" else "إظهار المفتاح",
                        tint = TextGray
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextWhite,
                unfocusedTextColor = TextWhite,
                focusedBorderColor = SaraCyan,
                unfocusedBorderColor = SaraBorderDark,
                focusedLabelColor = SaraCyan,
                unfocusedLabelColor = TextGray
            )
        )

        if (mode == SimliCallMode.COMPOSE) {
            OutlinedTextField(
                value = faceId,
                onValueChange = { faceId = it },
                label = { Text("Simli Face ID") },
                placeholder = { Text("مثال: 14c60d62-6ebf-424d-b626-1f4f91c33b04") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextWhite,
                    unfocusedTextColor = TextWhite,
                    focusedBorderColor = SaraCyan,
                    unfocusedBorderColor = SaraBorderDark,
                    focusedLabelColor = SaraCyan,
                    unfocusedLabelColor = TextGray
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SaraSurfaceDark)
                    .border(1.dp, SaraBorderDark, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "استماع تلقائي مستمر (Hands-Free)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextWhite
                    )
                    Text(
                        text = "تستمع سارة تلقائياً بمجرد انتهاء ردّها كالمكالمة الحقيقية",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextGray
                    )
                }
                Switch(
                    checked = handsFree,
                    onCheckedChange = { handsFree = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SaraDeepObsidian,
                        checkedTrackColor = KuwaitEmerald
                    )
                )
            }
        } else {
            OutlinedTextField(
                value = agentId,
                onValueChange = { agentId = it },
                label = { Text("Simli Agent ID") },
                placeholder = { Text("معرّف الوكيل من لوحة تحكم Simli") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextWhite,
                    unfocusedTextColor = TextWhite,
                    focusedBorderColor = SaraCyan,
                    unfocusedBorderColor = SaraBorderDark,
                    focusedLabelColor = SaraCyan,
                    unfocusedLabelColor = TextGray
                )
            )
        }

        Text(
            text = "🔒 يتم حفظ مفتاح Simli API محلياً داخل جهازك فقط، ولا يُرفع إلى GitHub أو أي خادم خارجي سوى api.simli.ai.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )

        val candidate = SimliSettings(
            apiKey = apiKey.trim(),
            faceId = faceId.trim(),
            agentId = agentId.trim(),
            mode = mode,
            handsFreeAutoListen = handsFree
        )

        Button(
            onClick = { onSaveAndStart(candidate) },
            enabled = candidate.isReadyForCurrentMode,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = KuwaitEmerald,
                contentColor = SaraDeepObsidian
            )
        ) {
            Icon(Icons.Default.VideoCall, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "حفظ وبدء المكالمة مع سارة",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
}
