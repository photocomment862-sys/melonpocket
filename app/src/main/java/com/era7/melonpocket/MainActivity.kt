package com.era7.melonpocket

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.webkit.URLUtil
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MelonPocketScreen(this) }
    }
}

private val blockedHosts = listOf("tiktok.com", "spotify.com", "youtube.com", "youtu.be")
private fun isAllowedMp3(raw: String): Boolean {
    return try {
        val uri = Uri.parse(raw.trim())
        val host = uri.host?.lowercase() ?: return false
        uri.scheme == "https" && blockedHosts.none { host == it || host.endsWith(".$it") } &&
            URLUtil.isValidUrl(raw.trim()) && (uri.lastPathSegment?.endsWith(".mp3", true) == true)
    } catch (_: Exception) { false }
}

@Composable
private fun MelonPocketScreen(context: Context) {
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("İzinli, doğrudan MP3 bağlantını yapıştır.") }
    var downloads by remember { mutableStateOf(listOf<String>()) }
    MaterialTheme(colorScheme = darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFFB7F34A))) {
        Scaffold { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("MelonPocket", style = MaterialTheme.typography.headlineMedium)
                Text("Kendi ses arşivin. Çevrimdışı dinle.")
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Doğrudan MP3 bağlantısı") }, singleLine = true)
                Button(onClick = {
                    if (!isAllowedMp3(url)) status = "Desteklenmeyen bağlantı. Yalnızca izinli, doğrudan HTTPS .mp3 dosyaları kabul edilir."
                    else try {
                        val name = URLUtil.guessFileName(url, null, "audio/mpeg").replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val req = DownloadManager.Request(Uri.parse(url.trim()))
                            .setTitle(name).setMimeType("audio/mpeg")
                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MUSIC, name)
                        (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                        downloads = downloads + name
                        status = "İndirme kuyruğa eklendi: $name"
                        url = ""
                    } catch (e: Exception) { status = "İndirme başlatılamadı: ${e.message}" }
                }, Modifier.fillMaxWidth()) { Text("MP3 olarak kaydet") }
                Text(status)
                HorizontalDivider()
                Text("İndirme listem", style = MaterialTheme.typography.titleLarge)
                if (downloads.isEmpty()) Text("Henüz indirme yok.")
                LazyColumn { items(downloads) { name -> ListItem(headlineContent = { Text(name) }, supportingContent = { Text("Cihazda saklanır") }) } }
                Text("Yalnızca indirme iznine sahip olduğun doğrudan MP3 dosyaları. Platform bağlantılarından müzik çıkarılmaz.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
