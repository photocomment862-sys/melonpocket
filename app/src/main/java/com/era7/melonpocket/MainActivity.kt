package com.era7.melonpocket

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileInputStream

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MelonPocketScreen(this) }
    }
}

private enum class LinkKind { YOUTUBE, TIKTOK, DIRECT_MEDIA, OTHER }

private fun classifyLink(raw: String): Pair<LinkKind, Uri?> {
    return try {
        val uri = Uri.parse(raw.trim())
        val host = uri.host?.lowercase() ?: return LinkKind.OTHER to null
        if (uri.scheme != "https") return LinkKind.OTHER to uri
        val kind = when {
            host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtu.be" -> LinkKind.YOUTUBE
            host == "tiktok.com" || host.endsWith(".tiktok.com") -> LinkKind.TIKTOK
            listOf(".mp3", ".mp4", ".m4a", ".wav", ".ogg", ".aac")
                .any { uri.path?.lowercase()?.endsWith(it) == true } -> LinkKind.DIRECT_MEDIA
            else -> LinkKind.OTHER
        }
        kind to uri
    } catch (_: Exception) {
        LinkKind.OTHER to null
    }
}

@Composable
private fun MelonPocketScreen(context: Context) {
    var link by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Bir TikTok / YouTube bağlantısı veya izinli medya dosyası bağlantısı ekle.") }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("") }
    var durationMs by remember { mutableLongStateOf(0L) }
    var startSeconds by remember { mutableFloatStateOf(0f) }
    var endSeconds by remember { mutableFloatStateOf(0f) }
    var exporting by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                retriever.release()
                if (duration <= 0L) {
                    status = "Bu dosyanın süresi okunamadı veya dosya desteklenmiyor."
                } else {
                    player?.release()
                    player = null
                    selectedUri = uri
                    selectedName = uri.lastPathSegment?.substringAfterLast('/') ?: "Medya dosyası"
                    durationMs = duration
                    startSeconds = 0f
                    endSeconds = duration / 1000f
                    status = "Dosya hazır. Önizle, başlangıç ve bitiş noktalarını seç."
                }
            } catch (e: Exception) {
                status = "Dosya açılamadı: ${e.message ?: "bilinmeyen hata"}"
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFFB7F34A),
        background = Color(0xFF10120E),
        surface = Color(0xFF1B1F18)
    )) {
        Scaffold { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("MelonPocket", style = MaterialTheme.typography.headlineLarge)
                Text("Seslerini ve videolarını tek yerde düzenle.", color = MaterialTheme.colorScheme.onSurfaceVariant)

                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("TikTok / YouTube / medya bağlantısı") },
                    placeholder = { Text("https://...") },
                    singleLine = true
                )
                Button(
                    onClick = {
                        val (kind, uri) = classifyLink(link)
                        when {
                            uri == null -> status = "Geçerli bir HTTPS bağlantısı gir."
                            kind == LinkKind.YOUTUBE || kind == LinkKind.TIKTOK -> {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                    status = "Resmî platform önizlemesi açıldı. Bu bağlantıdan uygulama içi indirme yapılmaz."
                                } catch (_: Exception) {
                                    status = "Bağlantı açılamadı."
                                }
                            }
                            kind == LinkKind.DIRECT_MEDIA -> {
                                try {
                                    val fileName = (uri.lastPathSegment ?: "melonpocket-media")
                                        .substringAfterLast('/')
                                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    val request = DownloadManager.Request(uri)
                                        .setTitle(fileName)
                                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "MelonPocket/$fileName")
                                    (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                                    status = "Doğrudan medya indirmesi başlatıldı. Dosyayı aşağıdan içe aktarabilirsin."
                                } catch (e: Exception) {
                                    status = "İndirme başlatılamadı: ${e.message}"
                                }
                            }
                            else -> status = "Bu bağlantı türü desteklenmiyor. TikTok ve YouTube bağlantıları resmî önizleme için açılır."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Bağlantıyı önizle / işle") }

                Text(
                    "TikTok ve YouTube bağlantıları resmî uygulama veya tarayıcıda açılır. Platform korumaları aşılmaz; yalnızca doğrudan indirme izni olan medya bağlantıları alınır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()
                Text("Cihazdan medya seç", style = MaterialTheme.typography.titleLarge)
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("audio/*", "video/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Ses / video dosyası içe aktar") }

                if (selectedUri != null) {
                    Text(selectedName, style = MaterialTheme.typography.titleMedium)
                    Text("Süre: ${formatTime(durationMs)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val previewUri = selectedUri ?: return@Button
                            try {
                                player?.release()
                                player = MediaPlayer.create(context, previewUri)
                                player?.start()
                                status = "Önizleme oynatılıyor."
                            } catch (e: Exception) {
                                status = "Önizleme başlatılamadı: ${e.message}"
                            }
                        }) { Text("▶ Önizle") }
                        OutlinedButton(onClick = {
                            player?.stop()
                            player?.release()
                            player = null
                            status = "Önizleme durduruldu."
                        }) { Text("Durdur") }
                    }

                    Text("Başlangıç: ${formatSeconds(startSeconds)}")
                    Slider(
                        value = startSeconds,
                        onValueChange = { startSeconds = it.coerceAtMost(endSeconds - 0.5f).coerceAtLeast(0f) },
                        valueRange = 0f..(durationMs / 1000f).coerceAtLeast(1f)
                    )
                    Text("Bitiş: ${formatSeconds(endSeconds)}")
                    Slider(
                        value = endSeconds,
                        onValueChange = { endSeconds = it.coerceAtLeast(startSeconds + 0.5f).coerceAtMost(durationMs / 1000f) },
                        valueRange = 0f..(durationMs / 1000f).coerceAtLeast(1f)
                    )
                    Button(
                        enabled = !exporting && endSeconds > startSeconds,
                        onClick = {
                            val input = selectedUri ?: return@Button
                            val outputDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                            if (outputDir == null) {
                                status = "Çıktı klasörü oluşturulamadı."
                            } else {
                                exporting = true
                                status = "Kesme işlemi başladı..."
                                val output = File(outputDir, "MelonPocket_${System.currentTimeMillis()}.mp4")
                                val clippingItem = MediaItem.Builder()
                                    .setUri(input)
                                    .setClippingConfiguration(
                                        MediaItem.ClippingConfiguration.Builder()
                                            .setStartPositionMs((startSeconds * 1000).toLong())
                                            .setEndPositionMs((endSeconds * 1000).toLong())
                                            .build()
                                    ).build()
                                val listener = object : Transformer.Listener {
                                    override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                                        try {
                                            val values = ContentValues().apply {
                                                put(MediaStore.Video.Media.DISPLAY_NAME, output.name)
                                                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                                                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MelonPocket")
                                            }
                                            val saved = context.contentResolver.insert(
                                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values
                                            )
                                            if (saved != null) {
                                                context.contentResolver.openOutputStream(saved)?.use { stream ->
                                                    FileInputStream(output).use { it.copyTo(stream) }
                                                }
                                                status = "Kesilen MP4 dosyası Filmler/MelonPocket klasörüne kaydedildi."
                                            } else {
                                                status = "Kesildi ancak Galeri'ye kaydedilemedi: ${output.absolutePath}"
                                            }
                                        } catch (e: Exception) {
                                            status = "Kesildi ancak kaydetme hatası: ${e.message}"
                                        } finally {
                                            output.delete()
                                            exporting = false
                                        }
                                    }

                                    override fun onError(
                                        composition: androidx.media3.transformer.Composition,
                                        exportResult: ExportResult,
                                        exportException: ExportException
                                    ) {
                                        output.delete()
                                        exporting = false
                                        status = "Bu medya biçimi kesilemedi: ${exportException.message}"
                                    }
                                }
                                try {
                                    val transformer = Transformer.Builder(context).addListener(listener).build()
                                    transformer.start(EditedMediaItem.Builder(clippingItem).build(), output.absolutePath)
                                } catch (e: Exception) {
                                    output.delete()
                                    exporting = false
                                    status = "Kesme başlatılamadı: ${e.message}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (exporting) "Kesiliyor..." else "Seçili bölümü MP4 olarak dışa aktar")
                    }
                    Text(
                        "Not: Bu ilk sürüm kesilmiş çıktıyı MP4 olarak kaydeder. MP3 dönüştürme henüz eklenmedi. Bazı codec veya dosya türleri desteklenmeyebilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(status, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private fun formatTime(milliseconds: Long): String = formatSeconds(milliseconds / 1000f)

private fun formatSeconds(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}
