@file:OptIn(ExperimentalMaterial3Api::class)

package com.soundpocket

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

val Lime = Color(0xFFB7F34A)

data class Sound(
    val id: String, val name: String, val path: String, val durMs: Long,
    val startMs: Long, val endMs: Long, val fav: Boolean, val playlist: String
)

fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

// ---- Kayıt: SharedPreferences + JSON ----
class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("lib", Context.MODE_PRIVATE)

    fun load(): List<Sound> = try {
        val a = JSONArray(sp.getString("s", "[]") ?: "[]")
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            Sound(
                o.getString("id"), o.getString("name"), o.getString("path"), o.getLong("dur"),
                o.getLong("start"), o.getLong("end"), o.getBoolean("fav"), o.getString("pl")
            )
        }
    } catch (e: Exception) { emptyList() }

    fun save(l: List<Sound>) {
        val a = JSONArray()
        l.forEach {
            a.put(
                JSONObject().put("id", it.id).put("name", it.name).put("path", it.path)
                    .put("dur", it.durMs).put("start", it.startMs).put("end", it.endMs)
                    .put("fav", it.fav).put("pl", it.playlist)
            )
        }
        sp.edit().putString("s", a.toString()).apply()
    }
}

// ---- İçe aktarma: dosyayı uygulamaya kopyalar (izin sorunu olmaz) ----
fun importSound(ctx: Context, uri: Uri): Sound? = try {
    var name = "Ses"
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) name = c.getString(0) ?: name
    }
    val id = UUID.randomUUID().toString()
    val f = File(ctx.filesDir, id)
    ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    val r = MediaMetadataRetriever()
    r.setDataSource(f.path)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
    r.release()
    Sound(id, name.substringBeforeLast('.'), f.path, d, 0L, d, false, "")
} catch (e: Exception) { null }

// ---- Oynatıcı: seçilen aralığı döngüde çalar ----
class Player {
    private var mp: MediaPlayer? = null
    private var s: Sound? = null
    private val h = Handler(Looper.getMainLooper())
    var current by mutableStateOf<String?>(null)
    var playing by mutableStateOf(false)
    var pos by mutableLongStateOf(0L)

    private val tick = object : Runnable {
        override fun run() {
            val m = mp ?: return
            val sn = s ?: return
            if (!m.isPlaying) return
            pos = m.currentPosition.toLong()
            if (pos >= sn.endMs) m.seekTo(sn.startMs.toInt())
            h.postDelayed(this, 40)
        }
    }

    private fun startTick() { h.removeCallbacks(tick); h.post(tick) }

    fun play(sound: Sound) {
        stop()
        try {
            s = sound
            mp = MediaPlayer().apply {
                setDataSource(sound.path)
                prepare()
                seekTo(sound.startMs.toInt())
                setOnCompletionListener { m ->
                    m.seekTo((s?.startMs ?: 0L).toInt()); m.start(); startTick()
                }
                start()
            }
            current = sound.id; playing = true; startTick()
        } catch (e: Exception) { stop() }
    }

    fun toggle() {
        val m = mp ?: return
        if (m.isPlaying) { m.pause(); playing = false } else { m.start(); playing = true; startTick() }
    }

    fun update(n: Sound) {
        if (s?.id != n.id) return
        s = n
        val m = mp ?: return
        val p = m.currentPosition
        if (p < n.startMs || p > n.endMs) m.seekTo(n.startMs.toInt())
    }

    fun stop() {
        h.removeCallbacks(tick)
        mp?.release(); mp = null; s = null
        current = null; playing = false
    }
}

class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Lime, onPrimary = Color.Black)) {
                App(shared) { shared = emptyList() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun readIntent(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val u = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (u != null) shared = listOf(u)
    }
}

@Composable
fun App(shared: List<Uri>, onConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val list = remember { mutableStateListOf<Sound>().apply { addAll(store.load()) } }
    val player = remember { Player() }
    val main = remember { Handler(Looper.getMainLooper()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Tümü") }
    DisposableEffect(Unit) { onDispose { player.stop() } }

    fun add(uri: Uri) {
        Thread {
            importSound(ctx, uri)?.let { s -> main.post { list.add(0, s); store.save(list) } }
        }.start()
    }

    fun upd(n: Sound) {
        val i = list.indexOfFirst { it.id == n.id }
        if (i >= 0) { list[i] = n; store.save(list); player.update(n) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { add(it) }
    }
    LaunchedEffect(shared) {
        if (shared.isNotEmpty()) { shared.forEach { add(it) }; onConsumed() }
    }

    val filters = listOf("Tümü", "Favoriler") + list.map { it.playlist }.filter { it.isNotBlank() }.distinct()
    val f = if (filter in filters) filter else "Tümü"
    val shown = list.filter { s ->
        (f == "Tümü" || (f == "Favoriler" && s.fav) || s.playlist == f) && s.name.contains(query, true)
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF0E0E12)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "SoundPocket", color = Color.White, fontSize = 26.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
            )
            Button(onClick = { picker.launch(arrayOf("audio/*", "video/*")) }) { Text("+ Ekle") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, placeholder = { Text("Ara") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            items(filters) { n -> FilterChip(selected = n == f, onClick = { filter = n }, label = { Text(n) }) }
        }
        if (shown.isEmpty()) {
            Text(
                "Henüz ses yok. + Ekle ile ses/video seç ya da başka uygulamada Paylaş → SoundPocket.",
                color = Color.Gray
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { s ->
                SoundRow(s, player, { upd(it) }) {
                    if (player.current == s.id) player.stop()
                    File(s.path).delete()
                    list.removeAll { it.id == s.id }
                    store.save(list)
                }
            }
        }
    }
}

@Composable
fun SoundRow(s: Sound, player: Player, onChange: (Sound) -> Unit, onDelete: () -> Unit) {
    val active = player.current == s.id
    Column(Modifier.fillMaxWidth().background(Color(0xFF1C1C26), RoundedCornerShape(12.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (active && player.playing) "⏸" else "▶", fontSize = 24.sp, color = Lime,
                modifier = Modifier.clickable { if (active) player.toggle() else player.play(s) }.padding(8.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(s.name, color = Color.White, maxLines = 1)
                Text(
                    fmt(s.endMs - s.startMs) + if (s.playlist.isNotBlank()) " · ${s.playlist}" else "",
                    color = Color.Gray, fontSize = 12.sp
                )
            }
            Text(
                if (s.fav) "★" else "☆", fontSize = 24.sp, color = Color(0xFFFFC107),
                modifier = Modifier.clickable { onChange(s.copy(fav = !s.fav)) }.padding(8.dp)
            )
        }
        if (active) {
            val max = maxOf(s.durMs, 1000L).toFloat()
            Text("Döngü: ${fmt(s.startMs)} – ${fmt(s.endMs)}", color = Color.White, fontSize = 12.sp)
            Slider(
                value = s.startMs.toFloat(),
                onValueChange = { v -> onChange(s.copy(startMs = v.toLong().coerceAtMost(s.endMs - 500).coerceAtLeast(0L))) },
                valueRange = 0f..max
            )
            Slider(
                value = s.endMs.toFloat(),
                onValueChange = { v -> onChange(s.copy(endMs = v.toLong().coerceAtLeast(s.startMs + 500))) },
                valueRange = 0f..max
            )
            LinearProgressIndicator(
                progress = { ((player.pos - s.startMs).toFloat() / maxOf(s.endMs - s.startMs, 1L)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = s.playlist, onValueChange = { onChange(s.copy(playlist = it)) },
                label = { Text("Çalma listesi") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            TextButton(onClick = onDelete) { Text("Sil", color = Color(0xFFFF5252)) }
        }
    }
}
