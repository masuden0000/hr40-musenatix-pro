package id.musenatix.pro.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import id.musenatix.pro.data.SlotStore
import id.musenatix.pro.data.SupabaseMuseTalkClient
import id.musenatix.pro.notifications.MuseTalkNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun MuseTalkTab(
    config: SlotStore.SupabaseConfig,
    onConfigUpdated: (SlotStore.SupabaseConfig) -> Unit
) {
    if (!config.isConfigured) {
        MuseTalkSetupView(config = config, onSave = onConfigUpdated)
        return
    }

    if (config.preferWebBridge) {
        MuseTalkWebBridgeView(
            config = config,
            onSwitchNative = {
                val updated = config.copy(preferWebBridge = false)
                SlotStore.saveSupabaseConfig(context = it, config = updated)
                onConfigUpdated(updated)
            }
        )
    } else {
        MuseTalkNativeView(
            config = config,
            onSwitchWebBridge = { ctx ->
                val updated = config.copy(preferWebBridge = true)
                SlotStore.saveSupabaseConfig(ctx, updated)
                onConfigUpdated(updated)
            }
        )
    }
}

@Composable
private fun MuseTalkSetupView(
    config: SlotStore.SupabaseConfig,
    onSave: (SlotStore.SupabaseConfig) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(config.memberName) }
    var url by remember { mutableStateOf(config.url) }
    var key by remember { mutableStateOf(config.anonKey) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "MUSE TALK",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Hubungkan Supabase Kamu",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Mendukung tabel Stage 2 (mt_*) dan fallback otomatis ke dokumen app_data.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Nama Kamu") },
            placeholder = { Text("Misal: Owner") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Alamat Supabase (Project URL)") },
            placeholder = { Text("https://proyek-kamu.supabase.co") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Kunci Anon / Publishable") },
            placeholder = { Text("eyJ... atau sb_publishable_...") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(text = error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val cleanUrl = url.trim().trimEnd('/')
                when {
                    name.isBlank() -> error = "Nama wajib diisi."
                    !cleanUrl.startsWith("https://") -> error = "Alamat Supabase harus diawali https://."
                    key.isBlank() -> error = "Kunci anon wajib diisi."
                    else -> {
                        error = null
                        val updated = config.copy(
                            memberName = name.trim(),
                            url = cleanUrl,
                            anonKey = key.trim()
                        )
                        SlotStore.saveSupabaseConfig(context, updated)
                        MuseTalkNotifier.syncSchedule(context)
                        onSave(updated)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Simpan & Hubungkan")
        }
    }
}

@Composable
private fun MuseTalkNativeView(
    config: SlotStore.SupabaseConfig,
    onSwitchWebBridge: (android.content.Context) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var currentRoom by remember { mutableStateOf("umum") }
    var snapshot by remember { mutableStateOf<SupabaseMuseTalkClient.SyncSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var composerText by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<SupabaseMuseTalkClient.ChatMessage?>(null) }
    var showMembersDialog by remember { mutableStateOf(false) }
    var showNewRoomDialog by remember { mutableStateOf(false) }
    var newRoomInput by remember { mutableStateOf("") }

    suspend fun loadNow(showSpinner: Boolean = false) {
        if (showSpinner) loading = true
        try {
            val client = SupabaseMuseTalkClient(config)
            val snap = withContext(Dispatchers.IO) { client.fetchSnapshot(currentRoom) }
            val previousMaxCid = snapshot?.messages?.lastOrNull()?.cid
            snapshot = snap
            errorMsg = null
            if (snap.mode == SupabaseMuseTalkClient.BackendMode.STAGE2 && snap.maxRev > 0L) {
                SlotStore.setLastSeenRev(context, snap.maxRev)
            } else if (snap.legacySeq > 0L) {
                SlotStore.setLastSeenSeq(context, snap.legacySeq)
            }
            val newest = snap.messages.lastOrNull()
            if (previousMaxCid != null && newest != null && newest.cid != previousMaxCid && newest.sender != config.memberName) {
                MuseTalkNotifier.showMessageNotification(context, newest.sender, newest.room, newest.body)
            }
        } catch (e: Exception) {
            errorMsg = e.message ?: "Gagal terhubung ke Supabase"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(config, currentRoom) {
        loadNow(showSpinner = true)
        while (true) {
            delay(8_000L)
            try {
                val client = SupabaseMuseTalkClient(config)
                val (mode, cursor) = withContext(Dispatchers.IO) { client.probeFingerprint() }
                val current = snapshot
                val changed = current == null ||
                    (mode == SupabaseMuseTalkClient.BackendMode.STAGE2 && cursor > current.maxRev) ||
                    (mode == SupabaseMuseTalkClient.BackendMode.LEGACY_APP_DATA && cursor > current.legacySeq)
                if (changed) {
                    loadNow(showSpinner = false)
                }
            } catch (_: Exception) {
                // Keep polling silently
            }
        }
    }

    LaunchedEffect(snapshot?.messages?.size) {
        val count = snapshot?.messages?.size ?: 0
        if (count > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Top header bar
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = snapshot?.roomName ?: "Muse Talk",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val modeLabel = when (snapshot?.mode) {
                            SupabaseMuseTalkClient.BackendMode.STAGE2 -> "Stage 2 (mt_*)"
                            SupabaseMuseTalkClient.BackendMode.LEGACY_APP_DATA -> "Legacy (app_data)"
                            null -> "Menghubungkan…"
                        }
                        Text(
                            text = "$modeLabel · ${snapshot?.members?.size ?: 0} anggota",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onSwitchWebBridge(context) }) {
                            Text("Web UI", fontSize = 12.sp)
                        }
                        IconButton(onClick = { showMembersDialog = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Group, "Anggota", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { scope.launch { loadNow(showSpinner = true) } },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, "Muat ulang", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Rooms selector (available in Stage 2)
                val rooms = snapshot?.rooms ?: listOf("umum")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rooms.forEach { room ->
                        FilterChip(
                            selected = room == currentRoom,
                            onClick = { currentRoom = room },
                            label = { Text("#$room", fontSize = 12.sp) }
                        )
                    }
                    if (snapshot?.mode == SupabaseMuseTalkClient.BackendMode.STAGE2) {
                        IconButton(onClick = { showNewRoomDialog = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Add, "Ruangan baru", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (errorMsg != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMsg!!,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val msgs = snapshot?.messages.orEmpty()
            if (loading && msgs.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (msgs.isEmpty()) {
                Text(
                    text = "Belum ada pesan di #$currentRoom.\nKirim pesan pertama untuk menyapa Muse.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(msgs, key = { it.cid }) { msg ->
                        val isOwn = msg.sender == config.memberName
                        MessageBubble(
                            message = msg,
                            isOwn = isOwn,
                            replyPreview = msg.replyToCid?.let { rcid ->
                                msgs.find { it.cid == rcid }?.let { "${it.sender}: ${it.body.take(48)}" }
                            },
                            onReply = { replyTo = msg }
                        )
                    }
                }
            }
        }

        replyTo?.let { target ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Reply, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Balas ${target.sender}: ${target.body}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { replyTo = null }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, "Batal balas", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Composer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            OutlinedTextField(
                value = composerText,
                onValueChange = { composerText = it },
                placeholder = { Text("Tulis pesan ke #$currentRoom…") },
                maxLines = 4,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                enabled = composerText.isNotBlank() && !sending,
                onClick = {
                    val textToSend = composerText.trim()
                    val mode = snapshot?.mode ?: SupabaseMuseTalkClient.BackendMode.STAGE2
                    val replyCid = replyTo?.cid
                    sending = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                SupabaseMuseTalkClient(config).sendMessage(
                                    mode = mode,
                                    room = currentRoom,
                                    body = textToSend,
                                    replyToCid = replyCid
                                )
                            }
                            composerText = ""
                            replyTo = null
                            loadNow(showSpinner = false)
                        } catch (e: Exception) {
                            errorMsg = e.message ?: "Gagal mengirim pesan"
                        } finally {
                            sending = false
                        }
                    }
                }
            ) {
                if (sending) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Send, "Kirim", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (showMembersDialog) {
        val members = snapshot?.members.orEmpty()
        AlertDialog(
            onDismissRequest = { showMembersDialog = false },
            title = { Text("Anggota (${members.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (members.isEmpty()) {
                        Text("Belum ada anggota terdaftar.", fontSize = 13.sp)
                    } else {
                        members.forEach { m ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                                ) {
                                    Text(
                                        text = m.name.take(1).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(m.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    val sub = listOf(m.role, m.division).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMembersDialog = false }) { Text("Tutup") }
            }
        )
    }

    if (showNewRoomDialog) {
        AlertDialog(
            onDismissRequest = { showNewRoomDialog = false },
            title = { Text("Buat / Buka Ruangan") },
            text = {
                OutlinedTextField(
                    value = newRoomInput,
                    onValueChange = { newRoomInput = it },
                    singleLine = true,
                    label = { Text("Nama ruangan (mis. konten, dev)") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleaned = newRoomInput.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-")
                    if (cleaned.isNotBlank()) currentRoom = cleaned
                    newRoomInput = ""
                    showNewRoomDialog = false
                }) { Text("Buka") }
            },
            dismissButton = {
                TextButton(onClick = { showNewRoomDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun MessageBubble(
    message: SupabaseMuseTalkClient.ChatMessage,
    isOwn: Boolean,
    replyPreview: String?,
    onReply: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start
    ) {
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isOwn) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clickable(onClick = onReply)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = message.sender,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = message.createdAt.take(16).replace("T", " "),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!replyPreview.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = replyPreview,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(text = message.body, fontSize = 14.sp)
                if (message.reactions.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.reactions.forEach { (emoji, users) ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "$emoji ${users.size}",
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MuseTalkWebBridgeView(
    config: SlotStore.SupabaseConfig,
    onSwitchNative: (android.content.Context) -> Unit
) {
    val context = LocalContext.current
    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text("Muse Talk Web Bridge", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                TextButton(onClick = { onSwitchNative(context) }) {
                    Text("Kembali ke Native Stage 2", fontSize = 12.sp)
                }
            }
        }

        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun notify(title: String, body: String) {
                                MuseTalkNotifier.showMessageNotification(ctx, title, "umum", body)
                            }
                        },
                        "AndroidNotifBridge"
                    )
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url ?: return null
                            return assetLoader.shouldInterceptRequest(url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            val cfgJson = JSONObject().apply {
                                put("name", config.memberName)
                                put("url", config.url)
                                put("key", config.anonKey)
                            }.toString()
                            val injectJs = """
                                (function(){
                                  try {
                                    var target = $cfgJson;
                                    var cur = localStorage.getItem('musetalk-bridge-config');
                                    if (!cur) {
                                      localStorage.setItem('musetalk-bridge-config', JSON.stringify(target));
                                      localStorage.setItem('musetalk-bridge-notifications', 'on');
                                      location.reload();
                                      return;
                                    }
                                    window.Notification = function(title, opts) {
                                      try { AndroidNotifBridge.notify(String(title||'Muse Talk'), String((opts&&opts.body)||'')); } catch(e){}
                                      this.close = function(){};
                                    };
                                    window.Notification.permission = 'granted';
                                    window.Notification.requestPermission = function(){ return Promise.resolve('granted'); };
                                  } catch(e){}
                                })();
                            """.trimIndent()
                            view?.evaluateJavascript(injectJs, null)
                        }
                    }
                    loadUrl("https://appassets.androidplatform.net/assets/musetalk/index.html")
                }
            }
        )
    }
}
