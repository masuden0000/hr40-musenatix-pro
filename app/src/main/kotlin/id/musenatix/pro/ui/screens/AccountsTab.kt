package id.musenatix.pro.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.musenatix.pro.data.SlotStore
import id.musenatix.pro.slots.SlotLauncher
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountsTab(
    slots: List<SlotStore.SlotInfo>,
    onRefreshSlots: () -> Unit
) {
    val context = LocalContext.current
    var renameTarget by remember { mutableStateOf<SlotStore.SlotInfo?>(null) }
    var renameText by remember { mutableStateOf("") }
    var resetTarget by remember { mutableStateOf<SlotStore.SlotInfo?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = "AKUN MUSE",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "10 Slot Terisolasi",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Setiap slot berjalan di proses & folder cookie terpisah.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(slots, key = { it.slot }) { info ->
                SlotCard(
                    info = info,
                    onOpen = {
                        val intent = Intent(context, SlotLauncher.activityClassFor(info.slot))
                        context.startActivity(intent)
                    },
                    onRename = {
                        renameTarget = info
                        renameText = info.name
                    },
                    onReset = { resetTarget = info }
                )
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Ubah Nama Slot ${target.slot}") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Nama akun") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleaned = renameText.trim().ifBlank { "Akun ${target.slot}" }
                    SlotStore.updateSlot(context, target.slot) { it.copy(name = cleaned) }
                    renameTarget = null
                    onRefreshSlots()
                }) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal") }
            }
        )
    }

    resetTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { resetTarget = null },
            title = { Text("Reset ${target.name}?") },
            text = {
                Text("Cookie, cache, dan penyimpanan login slot ${target.slot} akan dihapus. Slot lain tetap aman.")
            },
            confirmButton = {
                TextButton(onClick = {
                    clearSlotData(context, target.slot)
                    SlotStore.updateSlot(context, target.slot) {
                        it.copy(loggedIn = false, lastOpenedAt = 0L, lastUrl = "https://muse.ai")
                    }
                    resetTarget = null
                    onRefreshSlots()
                    Toast.makeText(context, "Data slot ${target.slot} dihapus", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { resetTarget = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun SlotCard(
    info: SlotStore.SlotInfo,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onReset: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (info.loggedIn) Color(0xFF4C63FF) else Color(0xFF2D344B)
                        )
                ) {
                    Text(
                        text = info.slot.toString(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (info.safeMode) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = "Mode Aman",
                            tint = Color(0xFF66E3A0),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (info.loggedIn) Color(0x264CE09B) else Color(0x269AA4C2)
                    ) {
                        Text(
                            text = if (info.loggedIn) "Masuk" else "Kosong",
                            color = if (info.loggedIn) Color(0xFF5DE3A5) else Color(0xFF9AA4C2),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = info.name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatLastOpened(info.lastOpenedAt),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row {
                    IconButton(onClick = onRename, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Edit, "Ubah nama", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onReset, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, "Reset slot", modifier = Modifier.size(16.dp))
                    }
                }
                IconButton(onClick = onOpen, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Rounded.OpenInNew,
                        "Buka akun",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun formatLastOpened(ts: Long): String {
    if (ts <= 0L) return "Ketuk untuk masuk"
    val diff = System.currentTimeMillis() - ts
    return when {
        diff < 60_000L -> "Baru saja dibuka"
        diff < 3_600_000L -> "${diff / 60_000L} mnt lalu"
        else -> "Dibuka ${SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(ts))}"
    }
}

private fun clearSlotData(context: Context, slot: Int) {
    val dataDir = context.dataDir ?: return
    val candidates = listOf(
        File(dataDir, "app_webview_acc_$slot"),
        File(dataDir, "app_webview_acc$slot")
    )
    candidates.forEach { dir ->
        if (dir.exists()) dir.deleteRecursively()
    }
}
