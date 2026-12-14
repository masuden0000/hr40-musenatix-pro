package id.musenatix.pro.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.UUID

/**
 * Supabase client compatible with fnatyx/musetalk-bridge:
 * - Primary: Stage 2 (mt_messages, mt_members, mt_presence, mt_message_reactions, mt_fingerprint, mt_delta)
 * - Fallback: Legacy single-document app_data ('museBridge') + muse_bridge_fingerprint
 */
class SupabaseMuseTalkClient(private val config: SlotStore.SupabaseConfig) {

    enum class BackendMode { STAGE2, LEGACY_APP_DATA }

    data class ChatMessage(
        val cid: String,
        val room: String,
        val sender: String,
        val recipient: String,
        val body: String,
        val replyToCid: String?,
        val createdAt: String,
        val reactions: Map<String, List<String>> = emptyMap(),
        val rev: Long = 0L
    )

    data class Member(
        val name: String,
        val role: String,
        val division: String,
        val lastSeen: String
    )

    data class SyncSnapshot(
        val mode: BackendMode,
        val roomName: String,
        val rooms: List<String>,
        val members: List<Member>,
        val messages: List<ChatMessage>,
        val maxRev: Long,
        val legacySeq: Long
    )

    class LegacyFallbackException(message: String) : Exception(message)

    private fun baseUrl(): String = config.url.trim().trimEnd('/')

    private fun request(method: String, path: String, body: String? = null, prefer: String? = null): String {
        val conn = (URL("${baseUrl()}$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("apikey", config.anonKey)
            // Legacy JWT anon keys require Bearer Authorization; sb_publishable_ keys do not.
            if (config.anonKey.startsWith("eyJ") && config.anonKey.count { it == '.' } == 2) {
                setRequestProperty("Authorization", "Bearer ${config.anonKey}")
            }
            if (!prefer.isNullOrBlank()) {
                setRequestProperty("Prefer", prefer)
            }
            if (body != null) {
                doOutput = true
            }
        }
        try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            if (code !in 200..299) {
                if (code == 404 || text.contains("PGRST202") || text.contains("42P01") || text.contains("does not exist")) {
                    throw LegacyFallbackException("HTTP $code: $text")
                }
                throw IllegalStateException("Supabase HTTP $code: ${text.take(280)}")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Probes lightweight fingerprint first. Returns Pair(mode, cursorValue).
     */
    fun probeFingerprint(): Pair<BackendMode, Long> {
        return try {
            val raw = request("POST", "/rest/v1/rpc/mt_fingerprint", "{}")
            val arr = JSONArray(raw.ifBlank { "[]" })
            val row = arr.optJSONObject(0)
            val maxRev = row?.optLong("max_rev", 0L) ?: 0L
            // If mt_members is empty, Stage 2 hasn't been migrated yet -> fallback if app_data exists
            val membersCount = row?.optLong("members", 0L) ?: 0L
            val messagesCount = row?.optLong("messages", 0L) ?: 0L
            if (membersCount == 0L && messagesCount == 0L) {
                // Check if legacy app_data has content
                val legacySeq = probeLegacySeqOrZero()
                if (legacySeq > 0L) return BackendMode.LEGACY_APP_DATA to legacySeq
            }
            BackendMode.STAGE2 to maxRev
        } catch (_: LegacyFallbackException) {
            BackendMode.LEGACY_APP_DATA to probeLegacySeqOrZero()
        }
    }

    private fun probeLegacySeqOrZero(): Long {
        return try {
            val raw = request("POST", "/rest/v1/rpc/muse_bridge_fingerprint", "{\"doc_key\":\"museBridge\"}")
            val arr = JSONArray(raw.ifBlank { "[]" })
            arr.optJSONObject(0)?.optLong("seq", 0L) ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun fetchSnapshot(room: String = "umum"): SyncSnapshot {
        return try {
            fetchStage2Snapshot(room)
        } catch (_: LegacyFallbackException) {
            fetchLegacySnapshot()
        }
    }

    private fun fetchStage2Snapshot(room: String): SyncSnapshot {
        val fpArr = JSONArray(request("POST", "/rest/v1/rpc/mt_fingerprint", "{}").ifBlank { "[]" })
        val fpRow = fpArr.optJSONObject(0)
        val maxRev = fpRow?.optLong("max_rev", 0L) ?: 0L
        val memberCount = fpRow?.optLong("members", 0L) ?: 0L
        val msgCount = fpRow?.optLong("messages", 0L) ?: 0L
        if (memberCount == 0L && msgCount == 0L) {
            val legacy = tryFetchLegacyIfNonEmpty()
            if (legacy != null) return legacy
        }

        val membersJson = JSONArray(
            request("GET", "/rest/v1/mt_members?select=name,role,division&deleted_at=is.null")
        )
        val presenceJson = JSONArray(
            request("GET", "/rest/v1/mt_presence?select=member_name,last_seen")
        )
        val presenceMap = mutableMapOf<String, String>()
        for (i in 0 until presenceJson.length()) {
            val p = presenceJson.getJSONObject(i)
            presenceMap[p.optString("member_name")] = p.optString("last_seen", "")
        }

        val members = mutableListOf<Member>()
        for (i in 0 until membersJson.length()) {
            val m = membersJson.getJSONObject(i)
            val name = m.optString("name")
            if (name.isNotBlank()) {
                members.add(
                    Member(
                        name = name,
                        role = m.optString("role", ""),
                        division = m.optString("division", ""),
                        lastSeen = presenceMap[name].orEmpty()
                    )
                )
            }
        }

        val encodedRoom = URLEncoder.encode(room, "UTF-8")
        val msgsRaw = request(
            "GET",
            "/rest/v1/mt_messages?room=eq.$encodedRoom&deleted_at=is.null&order=id.desc&limit=80"
        )
        val msgsJson = JSONArray(msgsRaw)
        val cids = mutableListOf<String>()
        val tempMessages = mutableListOf<ChatMessage>()
        for (i in msgsJson.length() - 1 downTo 0) {
            val row = msgsJson.getJSONObject(i)
            val cid = row.optString("cid")
            cids.add(cid)
            tempMessages.add(
                ChatMessage(
                    cid = cid,
                    room = row.optString("room", "umum"),
                    sender = row.optString("sender", "Anonim"),
                    recipient = row.optString("recipient", "semua"),
                    body = row.optString("body", ""),
                    replyToCid = row.optString("reply_to_cid").takeIf { it.isNotBlank() && it != "null" },
                    createdAt = row.optString("created_at", ""),
                    rev = row.optLong("rev", 0L)
                )
            )
        }

        // Fetch reactions for visible messages
        val reactionsByCid = mutableMapOf<String, MutableMap<String, MutableList<String>>>()
        if (cids.isNotEmpty()) {
            val reactRaw = request(
                "GET",
                "/rest/v1/mt_message_reactions?deleted_at=is.null&select=message_cid,member_name,emoji&limit=400"
            )
            val reactArr = JSONArray(reactRaw)
            for (i in 0 until reactArr.length()) {
                val r = reactArr.getJSONObject(i)
                val mCid = r.optString("message_cid")
                val emoji = r.optString("emoji")
                val who = r.optString("member_name")
                if (mCid.isNotBlank() && emoji.isNotBlank() && who.isNotBlank()) {
                    val emojiMap = reactionsByCid.getOrPut(mCid) { mutableMapOf() }
                    emojiMap.getOrPut(emoji) { mutableListOf() }.add(who)
                }
            }
        }

        // Discover available rooms from recent messages
        val roomsRaw = request(
            "GET",
            "/rest/v1/mt_messages?deleted_at=is.null&select=room&order=id.desc&limit=150"
        )
        val roomsArr = JSONArray(roomsRaw)
        val roomsSet = linkedSetOf("umum")
        for (i in 0 until roomsArr.length()) {
            val rName = roomsArr.getJSONObject(i).optString("room", "umum").trim()
            if (rName.isNotBlank()) roomsSet.add(rName)
        }
        roomsSet.add(room)

        val finalMessages = tempMessages.map { msg ->
            msg.copy(reactions = reactionsByCid[msg.cid]?.mapValues { it.value.toList() }.orEmpty())
        }

        // Touch member + presence quietly
        ensureStage2MemberAndPresence()

        return SyncSnapshot(
            mode = BackendMode.STAGE2,
            roomName = if (room == "umum") "Muse Talk" else "#$room",
            rooms = roomsSet.toList(),
            members = members.sortedBy { it.name.lowercase() },
            messages = finalMessages,
            maxRev = maxRev,
            legacySeq = 0L
        )
    }

    private fun ensureStage2MemberAndPresence() {
        try {
            val now = Instant.now().toString()
            val memberBody = JSONArray().put(
                JSONObject().apply {
                    put("name", config.memberName)
                    put("role", "Owner")
                }
            ).toString()
            request(
                "POST",
                "/rest/v1/mt_members?on_conflict=name",
                memberBody,
                prefer = "resolution=ignore-duplicates,return=minimal"
            )
            val presenceBody = JSONArray().put(
                JSONObject().apply {
                    put("member_name", config.memberName)
                    put("last_seen", now)
                }
            ).toString()
            request(
                "POST",
                "/rest/v1/mt_presence?on_conflict=member_name",
                presenceBody,
                prefer = "resolution=merge-duplicates,return=minimal"
            )
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    private fun tryFetchLegacyIfNonEmpty(): SyncSnapshot? {
        return try {
            val snap = fetchLegacySnapshot()
            if (snap.members.isNotEmpty() || snap.messages.isNotEmpty()) snap else null
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLegacySnapshot(): SyncSnapshot {
        val raw = request("GET", "/rest/v1/app_data?key=eq.museBridge&select=value")
        val arr = JSONArray(raw.ifBlank { "[]" })
        if (arr.length() == 0) {
            return SyncSnapshot(
                mode = BackendMode.LEGACY_APP_DATA,
                roomName = "Muse Talk",
                rooms = listOf("umum"),
                members = emptyList(),
                messages = emptyList(),
                maxRev = 0L,
                legacySeq = 0L
            )
        }
        val docStr = arr.getJSONObject(0).optString("value", "{}")
        val doc = JSONObject(docStr)
        val seq = doc.optLong("seq", 0L)
        val roomName = doc.optString("roomName", "Muse Talk").ifBlank { "Muse Talk" }

        val membersArr = doc.optJSONArray("members") ?: JSONArray()
        val members = mutableListOf<Member>()
        for (i in 0 until membersArr.length()) {
            val m = membersArr.optJSONObject(i) ?: continue
            val name = m.optString("name")
            if (name.isNotBlank()) {
                members.add(
                    Member(
                        name = name,
                        role = m.optString("role", ""),
                        division = "",
                        lastSeen = m.optString("lastSeen", "")
                    )
                )
            }
        }

        val msgsArr = doc.optJSONArray("messages") ?: JSONArray()
        val messages = mutableListOf<ChatMessage>()
        val startIdx = (msgsArr.length() - 80).coerceAtLeast(0)
        for (i in startIdx until msgsArr.length()) {
            val m = msgsArr.optJSONObject(i) ?: continue
            val cid = m.optString("id", "").ifBlank { "${m.optString("from")}-${m.optString("at")}" }
            val reactObj = m.optJSONObject("reactions")
            val reactMap = mutableMapOf<String, List<String>>()
            if (reactObj != null) {
                val keys = reactObj.keys()
                while (keys.hasNext()) {
                    val emoji = keys.next()
                    val whoArr = reactObj.optJSONArray(emoji) ?: continue
                    val list = (0 until whoArr.length()).mapNotNull { idx ->
                        whoArr.optString(idx).takeIf { it.isNotBlank() }
                    }
                    if (list.isNotEmpty()) reactMap[emoji] = list
                }
            }
            messages.add(
                ChatMessage(
                    cid = cid,
                    room = "umum",
                    sender = m.optString("from", "Anonim"),
                    recipient = m.optString("to", "semua"),
                    body = m.optString("text", ""),
                    replyToCid = m.optString("replyToId").takeIf { it.isNotBlank() && it != "null" },
                    createdAt = m.optString("at", ""),
                    reactions = reactMap
                )
            )
        }

        return SyncSnapshot(
            mode = BackendMode.LEGACY_APP_DATA,
            roomName = roomName,
            rooms = listOf("umum"),
            members = members.sortedBy { it.name.lowercase() },
            messages = messages,
            maxRev = 0L,
            legacySeq = seq
        )
    }

    fun sendMessage(
        mode: BackendMode,
        room: String,
        body: String,
        recipient: String = "semua",
        replyToCid: String? = null
    ) {
        val cleanBody = body.trim()
        if (cleanBody.isEmpty()) return
        val cid = "${config.memberName}-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(6)}"

        if (mode == BackendMode.STAGE2) {
            val row = JSONObject().apply {
                put("cid", cid)
                put("room", room.ifBlank { "umum" })
                put("sender", config.memberName)
                put("recipient", recipient.ifBlank { "semua" })
                put("body", cleanBody)
                if (!replyToCid.isNullOrBlank()) put("reply_to_cid", replyToCid)
            }
            request(
                "POST",
                "/rest/v1/mt_messages",
                JSONArray().put(row).toString(),
                prefer = "return=minimal"
            )
            ensureStage2MemberAndPresence()
            return
        }

        // Legacy app_data append with read-merge-upsert
        val raw = request("GET", "/rest/v1/app_data?key=eq.museBridge&select=value")
        val arr = JSONArray(raw.ifBlank { "[]" })
        val doc = if (arr.length() > 0) {
            JSONObject(arr.getJSONObject(0).optString("value", "{}"))
        } else {
            JSONObject().apply {
                put("seq", 0L)
                put("roomName", "Muse Talk")
                put("members", JSONArray())
                put("messages", JSONArray())
            }
        }

        val now = Instant.now().toString()
        val membersArr = doc.optJSONArray("members") ?: JSONArray().also { doc.put("members", it) }
        var foundMe = false
        for (i in 0 until membersArr.length()) {
            val m = membersArr.optJSONObject(i) ?: continue
            if (m.optString("name") == config.memberName) {
                m.put("lastSeen", now)
                foundMe = true
                break
            }
        }
        if (!foundMe) {
            membersArr.put(JSONObject().apply {
                put("name", config.memberName)
                put("role", "Owner")
                put("lastSeen", now)
            })
        }

        val msgsArr = doc.optJSONArray("messages") ?: JSONArray().also { doc.put("messages", it) }
        msgsArr.put(JSONObject().apply {
            put("id", cid)
            put("from", config.memberName)
            put("to", recipient.ifBlank { "semua" })
            put("text", cleanBody)
            put("at", now)
            if (!replyToCid.isNullOrBlank()) put("replyToId", replyToCid)
        })
        doc.put("seq", doc.optLong("seq", 0L) + 1L)

        val payload = JSONObject().apply {
            put("key", "museBridge")
            put("value", doc.toString())
        }.toString()
        request(
            "POST",
            "/rest/v1/app_data?on_conflict=key",
            payload,
            prefer = "resolution=merge-duplicates,return=minimal"
        )
    }

    fun fetchDeltaMessagesSince(sinceRev: Long): Pair<Long, List<ChatMessage>> {
        val raw = request(
            "POST",
            "/rest/v1/rpc/mt_delta",
            JSONObject().apply {
                put("since_rev", sinceRev)
                put("page_limit", 100)
            }.toString()
        )
        val obj = JSONObject(raw.ifBlank { "{}" })
        val nextRev = obj.optLong("next_rev", sinceRev)
        val changes = obj.optJSONArray("changes") ?: JSONArray()
        val newMessages = mutableListOf<ChatMessage>()
        for (i in 0 until changes.length()) {
            val ch = changes.optJSONObject(i) ?: continue
            if (ch.optString("entity") != "message") continue
            val row = ch.optJSONObject("row") ?: continue
            if (row.optString("deleted_at").let { it.isNotBlank() && it != "null" }) continue
            newMessages.add(
                ChatMessage(
                    cid = row.optString("cid"),
                    room = row.optString("room", "umum"),
                    sender = row.optString("sender", "Anonim"),
                    recipient = row.optString("recipient", "semua"),
                    body = row.optString("body", ""),
                    replyToCid = row.optString("reply_to_cid").takeIf { it.isNotBlank() && it != "null" },
                    createdAt = row.optString("created_at", ""),
                    rev = row.optLong("rev", 0L)
                )
            )
        }
        return nextRev to newMessages
    }
}
