package com.suaralive.translator.data

import android.content.Context
import com.suaralive.translator.model.TranscriptItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class TranscriptSession(
    val id: String,
    val title: String,
    val targetLangCode: String,
    val startedAt: Long,
    val items: List<TranscriptItem>
)

class TranscriptHistoryStore(context: Context) {
    private val file = File(context.filesDir, "la2ng_history.json")
    private val titleFmt = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault())

    @Synchronized
    fun loadSessions(): List<TranscriptSession> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val itemsArr = o.optJSONArray("items") ?: JSONArray()
                    val items = buildList {
                        for (j in 0 until itemsArr.length()) {
                            val it = itemsArr.getJSONObject(j)
                            add(
                                TranscriptItem(
                                    timestamp = it.optString("ts", ""),
                                    originalText = it.optString("orig", "—"),
                                    translatedText = it.optString("trans", "—")
                                )
                            )
                        }
                    }
                    add(
                        TranscriptSession(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Sesi"),
                            targetLangCode = o.optString("lang", "id"),
                            startedAt = o.optLong("startedAt", 0L),
                            items = items
                        )
                    )
                }
            }.filter { it.items.isNotEmpty() }.sortedByDescending { it.startedAt }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun startNewSession(targetLangCode: String): String {
        val sessions = loadSessions().toMutableList()
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        sessions.add(
            0,
            TranscriptSession(
                id = id,
                title = titleFmt.format(Date(now)),
                targetLangCode = targetLangCode.uppercase(),
                startedAt = now,
                items = emptyList()
            )
        )
        saveSessions(sessions.take(50))
        return id
    }

    @Synchronized
    fun appendItem(sessionId: String, item: TranscriptItem, targetLangCode: String) {
        val sessions = loadSessions().toMutableList()
        val idx = sessions.indexOfFirst { it.id == sessionId }
        if (idx >= 0) {
            val s = sessions[idx]
            sessions[idx] = s.copy(
                targetLangCode = targetLangCode.uppercase(),
                items = (s.items + item).takeLast(200)
            )
        } else {
            val now = System.currentTimeMillis()
            sessions.add(
                0,
                TranscriptSession(
                    id = sessionId,
                    title = titleFmt.format(Date(now)),
                    targetLangCode = targetLangCode.uppercase(),
                    startedAt = now,
                    items = listOf(item)
                )
            )
        }
        saveSessions(sessions.take(50))
    }

    @Synchronized
    fun deleteSession(sessionId: String) {
        saveSessions(loadSessions().filterNot { it.id == sessionId })
    }

    @Synchronized
    fun clearAll() {
        runCatching { if (file.exists()) file.delete() }
    }

    private fun saveSessions(sessions: List<TranscriptSession>) {
        runCatching {
            val arr = JSONArray()
            sessions.forEach { s ->
                val itemsArr = JSONArray()
                s.items.forEach { item ->
                    itemsArr.put(
                        JSONObject().apply {
                            put("ts", item.timestamp)
                            put("orig", item.originalText)
                            put("trans", item.translatedText)
                        }
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("lang", s.targetLangCode)
                        put("startedAt", s.startedAt)
                        put("items", itemsArr)
                    }
                )
            }
            file.writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
