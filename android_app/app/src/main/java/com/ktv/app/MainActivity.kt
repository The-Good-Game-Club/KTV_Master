package com.ktv.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class Scr {
    object Home : Scr()
    object Library : Scr()
    object Settings : Scr()
    data class NewJob(val jobId: String) : Scr()
    data class Progress(val jobId: String) : Scr()
    data class Result(val jobId: String) : Scr()
    data class Tune(val jobId: String) : Scr()
}

fun readStage(jobDir: File): String? {
    val f = File(jobDir, "state.json")
    if (!f.exists()) return null
    val m = Regex("\"stage\"\\s*:\\s*\"([A-Z_]+)\"").find(f.readText()) ?: return null
    return m.groupValues[1]
}

fun stageLabel(st: String): String = when (st) {
    "IMPORTED" -> "已匯入"
    "AUDIO_EXTRACTED" -> "抽出音軌"
    "SEPARATED" -> "人聲／伴奏分離"
    "ALIGNED" -> "歌詞對齊"
    "RENDERED" -> "燒錄完成"
    else -> if (st.startsWith("FAILED")) "失敗 ($st)" else st
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            try { File(getExternalFilesDir(null), "models").mkdirs() } catch (_: Exception) {}
        }

        var initial: Scr = Scr.Home
        val dbg = intent?.getStringExtra("job")
        if (dbg != null) {
            val jobDir = File(File(filesDir, "jobs"), dbg)
            jobDir.mkdirs()
            intent.getStringExtra("lyrics")?.let { File(jobDir, "lyrics.txt").writeText(it) }
            intent.getStringExtra("lang")?.let { File(jobDir, "lang.txt").writeText(it) }
            intent.getStringExtra("trans")?.let { File(jobDir, "trans.txt").writeText(it) }
            val oi = Intent(this, JobOrchestrator::class.java)
            oi.putExtra("job", dbg)
            oi.putExtra("input", intent.getStringExtra("input"))
            startForegroundService(oi)
            initial = Scr.Progress(dbg)
        }
        if (intent?.action == Intent.ACTION_SEND) {
            try {
                val shared: android.net.Uri? = intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                if (shared != null) {
                    val jobId = "s" + System.currentTimeMillis()
                    val jobDir = File(File(filesDir, "jobs"), jobId)
                    jobDir.mkdirs()
                    initial = Scr.NewJob(jobId)
                    val appCtx = applicationContext
                    Thread {
                        try {
                            appCtx.contentResolver.openInputStream(shared)?.use { inp ->
                                File(jobDir, "source.mp4").outputStream().use { out -> inp.copyTo(out) }
                            }
                            queryDisplayName(appCtx, shared)?.let { File(jobDir, "name.txt").writeText(it) }
                            android.util.Log.i("KTV_PIPE", "share copy ok " + File(jobDir, "source.mp4").length())
                        } catch (t: Throwable) { android.util.Log.w("KTV_PIPE", "share copy err " + t) }
                    }.start()
                }
            } catch (_: Throwable) {}
        }
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) { App(initial) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_SEND) {
            setIntent(intent)
            recreate()
        }
    }
}

@Composable
fun App(initial: Scr = Scr.Home) {
    val ctx = LocalContext.current
    var scr by remember { mutableStateOf(initial) }
    when (val s = scr) {
        is Scr.Home -> HomeScreen(ctx) { scr = it }
        is Scr.Library -> LibraryScreen(ctx) { scr = it }
        is Scr.Settings -> SettingsScreen(ctx) { scr = it }
        is Scr.NewJob -> NewJobScreen(ctx, s.jobId) { scr = it }
        is Scr.Progress -> ProgressScreen(ctx, s.jobId) { scr = it }
        is Scr.Result -> ResultScreen(ctx, s.jobId) { scr = it }
        is Scr.Tune -> TuneScreen(ctx, s.jobId) { scr = it }
    }
}

fun queryDisplayName(ctx: Context, uri: android.net.Uri): String? {
    return try {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Throwable) { null }
}

@Composable
fun HomeScreen(ctx: Context, go: (Scr) -> Unit) {
    val scope = rememberCoroutineScope()
    var copying by remember { mutableStateOf(false) }
    var showLic by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val ok = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!ok) permLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            copying = true
            scope.launch {
                val jobId = "j" + System.currentTimeMillis()
                val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
                jobDir.mkdirs()
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { inp ->
                        File(jobDir, "source.mp4").outputStream().use { out -> inp.copyTo(out) }
                    }
                    queryDisplayName(ctx, uri)?.let { File(jobDir, "name.txt").writeText(it) }
                }
                copying = false
                go(Scr.NewJob(jobId))
            }
        }
    }
    var refresh by remember { mutableStateOf(0) }
    val jobs = remember(refresh) {
        File(ctx.filesDir, "jobs").listFiles()?.filter { it.isDirectory }
            ?.sortedByDescending { it.lastModified() }?.take(6) ?: emptyList()
    }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("KTV (${FlavorInfo.DIST})", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { pick.launch(arrayOf("video/*", "audio/*")) }, enabled = !copying) {
            Text(if (copying) "匯入中…" else "＋ 匯入影片")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            scope.launch {
                val jobId = "s" + System.currentTimeMillis()
                val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
                withContext(Dispatchers.IO) {
                    jobDir.mkdirs()
                    ctx.assets.open("sample.mp4").use { inp ->
                        File(jobDir, "source.mp4").outputStream().use { out -> inp.copyTo(out) }
                    }
                    File(jobDir, "lyrics.txt").writeText("Twinkle twinkle little star\nHow I wonder what you are\n")
                    File(jobDir, "lrc.txt").writeText("[00:00.30]Twinkle twinkle little star\n[00:03.79]How I wonder what you are\n")
                    File(jobDir, "trans.txt").writeText("\n")
                    File(jobDir, "lang.txt").writeText("English")
                }
                val oi = Intent(ctx, JobOrchestrator::class.java)
                oi.putExtra("job", jobId)
                ctx.startForegroundService(oi)
                go(Scr.Progress(jobId))
            }
        }) { Text("🎬 10 秒範例試玩") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Library) }) { Text("📚 曲庫") }
        Spacer(Modifier.height(4.dp))
        Button(onClick = { go(Scr.Settings) }) { Text("⚙️ 設定") }
        Spacer(Modifier.height(4.dp))
        Text("ⓘ 開源授權", color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { showLic = true }.padding(vertical = 4.dp))
        if (showLic) {
            AlertDialog(
                onDismissRequest = { showLic = false },
                confirmButton = { TextButton(onClick = { showLic = false }) { Text("關閉") } },
                title = { Text("開源元件與授權") },
                text = { Text(LICENSES) }
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("最近工作", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (jobs.isEmpty()) Text("（未有工作）")
        jobs.forEach { d ->
            val st = readStage(d) ?: "NEW"
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("${d.name} — ${stageLabel(st)}",
                    modifier = Modifier.weight(1f).clickable {
                        if (st == "RENDERED") go(Scr.Result(d.name)) else go(Scr.Progress(d.name))
                    }.padding(vertical = 6.dp))
                val terminal = (st == "RENDERED" || st == "NEW" || st.startsWith("FAILED"))
                if (terminal) {
                    Text("刪除", modifier = Modifier.clickable {
                        d.deleteRecursively()
                        refresh++
                    }.padding(8.dp))
                }
            }
        }
    }
}

@Composable
fun NewJobScreen(ctx: Context, jobId: String, go: (Scr) -> Unit) {
    var lyrics by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf("Korean") }
    var key by remember { mutableStateOf(0) }
    val langs = listOf("Korean", "Chinese", "English")
    val jscope = rememberCoroutineScope()
    val txtPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) jscope.launch {
            val t = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } }.getOrNull()
            }
            if (t != null) lyrics = t
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("新工作 $jobId", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("歌詞（每行一句；可用 「歌詞 || 中文翻譯」）")
            Spacer(Modifier.width(8.dp))
            Button(onClick = { txtPick.launch(arrayOf("text/plain")) }) { Text("匯入 .txt") }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = lyrics, onValueChange = { lyrics = it },
            modifier = Modifier.fillMaxWidth().height(240.dp)
        )
        Spacer(Modifier.height(6.dp))
        var q by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf(listOf<LrcHit>()) }
        var searching by remember { mutableStateOf(false) }
        var lrcMsg by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        var info by remember { mutableStateOf("") }
        LaunchedEffect(jobId) {
            val jd = File(File(ctx.filesDir, "jobs"), jobId)
            val res = withContext(Dispatchers.IO) {
                val src = File(jd, "source.mp4")
                var k = 0
                while ((!src.exists() || src.length() == 0L) && k++ < 200) { Thread.sleep(100) }
                var nm = ""
                var durMs = 0L
                var w = 0
                var h = 0
                if (src.exists() && src.length() > 0) {
                    try { nm = File(jd, "name.txt").readText().trim() } catch (_: Throwable) {}
                    try {
                        val mmr = android.media.MediaMetadataRetriever()
                        mmr.setDataSource(src.absolutePath)
                        durMs = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        w = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                        h = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                        mmr.release()
                    } catch (_: Throwable) {}
                }
                listOf(nm, durMs.toString(), w.toString(), h.toString())
            }
            val nm = res[0]
            val durMs = res[1].toLongOrNull() ?: 0L
            val w = res[2].toIntOrNull() ?: 0
            val h = res[3].toIntOrNull() ?: 0
            val sb = StringBuilder()
            if (nm.isNotBlank()) sb.append("檔名: ").append(nm).append("　")
            if (durMs > 0) sb.append("時長 ").append(durMs / 1000).append(" 秒　")
            if (w > 0) sb.append(w).append("×").append(h).append("　")
            if (durMs > 600000) sb.append("⚠ 超過 10 分鐘")
            info = sb.toString()
            if (q.isEmpty() && nm.isNotBlank()) q = nm.substringBeforeLast('.')
        }
        if (info.isNotEmpty()) {
            Text(info)
            Spacer(Modifier.height(4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = q, onValueChange = { q = it },
                label = { Text("歌名 歌手（LRCLIB 搜尋）") }, modifier = Modifier.weight(1f), singleLine = true)
            Spacer(Modifier.width(8.dp))
            Button(enabled = q.isNotBlank() && !searching, onClick = {
                searching = true; lrcMsg = ""; hits = emptyList()
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { lrclibSearch(q) } }
                    searching = false
                    r.onSuccess { hits = it; lrcMsg = if (it.isEmpty()) "搵唔到，改個 keyword 試" else "揀一首（${it.size}）：" }
                        .onFailure { lrcMsg = "搜尋失敗：" + (it.message ?: "") }
                }
            }) { Text(if (searching) "…" else "搜 LRC") }
        }
        if (lrcMsg.isNotEmpty()) Text(lrcMsg)
        hits.forEach { h ->
            Text("${h.track} — ${h.artist} [${h.dur / 60}:${(h.dur % 60).toString().padStart(2, '0')}]",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().clickable {
                    lyrics = h.synced
                    hits = emptyList()
                    lrcMsg = "已填入 LRC：${h.track} — ${h.artist}"
                }.padding(vertical = 6.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            langs.forEach { L ->
                FilterChip(selected = lang == L, onClick = { lang = L }, label = { Text(L) })
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Key ")
            Button(onClick = { if (key > -12) key -= 1 }) { Text("−1") }
            Spacer(Modifier.width(6.dp))
            Text(if (key > 0) "+$key" else "$key")
            Spacer(Modifier.width(6.dp))
            Button(onClick = { if (key < 12) key += 1 }) { Text("+1") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { key = 0 }) { Text("重設") }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
            val isLrc = Regex("\\[\\d{1,2}:\\d{2}(\\.\\d+)?]").containsMatchIn(lyrics)
            if (isLrc) {
                File(jobDir, "lrc.txt").writeText(lyrics)
                val lines = lyrics.split("\n")
                val main = lines.joinToString("\n") { it.substringAfter("]", it).substringBefore("||").trim() }
                val trans = lines.joinToString("\n") { it.substringAfter("||", "").trim() }
                File(jobDir, "lyrics.txt").writeText(main)
                File(jobDir, "trans.txt").writeText(trans)
            } else {
                val lines = lyrics.split("\n")
                val main = lines.joinToString("\n") { it.substringBefore("||").trim() }
                val trans = lines.joinToString("\n") { it.substringAfter("||", "").trim() }
                File(jobDir, "lyrics.txt").writeText(main)
                File(jobDir, "trans.txt").writeText(trans)
                File(jobDir, "lrc.txt").delete()
            }
            File(jobDir, "lang.txt").writeText(lang)
            File(jobDir, "key.txt").writeText(key.toString())
            val oi = Intent(ctx, JobOrchestrator::class.java)
            oi.putExtra("job", jobId)
            ctx.startForegroundService(oi)
            go(Scr.Progress(jobId))
        }, enabled = lyrics.isNotBlank()) {
            Text("開始")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Home) }) { Text("返回") }
    }
}

@Composable
fun ProgressScreen(ctx: Context, jobId: String, go: (Scr) -> Unit) {
    var stage by remember { mutableStateOf("…") }
    var elapsed by remember { mutableStateOf(0) }
    val t0 = remember { System.currentTimeMillis() }
    LaunchedEffect(jobId) {
        while (true) {
            val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
            val st = readStage(jobDir)
            stage = st ?: "INIT"
            elapsed = ((System.currentTimeMillis() - t0) / 1000).toInt()
            if (st == "RENDERED") { go(Scr.Result(jobId)); break }
            if (st != null && st.startsWith("FAILED")) break
            delay(1000)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("處理中… $jobId", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text("階段：${stageLabel(stage)}")
        Text("已用：${elapsed}s")
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text("STAGE: $stage", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            ctx.stopService(Intent(ctx, JobOrchestrator::class.java))
            go(Scr.Home)
        }) { Text("取消") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Home) }) { Text("返回主頁") }
    }
}

@Composable
fun ResultScreen(ctx: Context, jobId: String, go: (Scr) -> Unit) {
    val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
    val out = File(jobDir, "out.mp4")
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("完成 ✓", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text("job: $jobId")
        Text("out.mp4: ${out.length() / 1024} KB")
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            val oi = Intent(ctx, JobOrchestrator::class.java)
            oi.putExtra("job", jobId)
            ctx.startForegroundService(oi)
            go(Scr.Progress(jobId))
        }) { Text("重新燒錄（跳過分離）") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Tune(jobId)) }) { Text("字幕微調") }
        Spacer(Modifier.height(8.dp))
        var msg by remember { mutableStateOf("") }
        val scope2 = rememberCoroutineScope()
        Button(onClick = {
            scope2.launch {
                msg = withContext(Dispatchers.IO) {
                    try {
                        val jd = File(ctx.filesDir, "jobs/$jobId")
                        val rawName = try { File(jd, "name.txt").readText().trim() } catch (_: Throwable) { "" }
                        val stem = (rawName.ifBlank { jobId }).substringBeforeLast('.').replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                        val pitch = try { File(jd, "key.txt").readText().trim() } catch (_: Throwable) { "" }
                        val range = try {
                            Regex("range=([^\n]+)").find(File(jd, "analysis.txt").readText())?.groupValues?.get(1)?.trim() ?: ""
                        } catch (_: Throwable) { "" }
                        val fname = if (range.isNotEmpty() && range != "?") "${stem}_${pitch.ifBlank { "0" }}_${range}.mp4" else "ktv_$jobId.mp4"
                        val values = ContentValues().apply {
                            put(MediaStore.Video.Media.DISPLAY_NAME, fname)
                            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/KTV")
                            put(MediaStore.Video.Media.IS_PENDING, 1)
                        }
                        val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        if (uri != null) {
                            ctx.contentResolver.openOutputStream(uri)?.use { o -> out.inputStream().use { i -> i.copyTo(o) } }
                            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                            ctx.contentResolver.update(uri, done, null, null)
                            "已存至 Movies/KTV"
                        } else "存相簿失敗 (uri null)"
                    } catch (e: Exception) { "存相簿失敗: ${e.message}" }
                }
            }
        }) { Text("儲存至相簿") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            try {
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", out)
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(i, "分享"))
            } catch (e: Exception) { msg = "分享失敗: ${e.message}" }
        }) { Text("分享影片") }
        if (msg.isNotEmpty()) Text(msg)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Home) }) { Text("返回主頁") }
    }
}

// ---------------- 4b-2b: subtitle tuning (MediaPlayer on mix44.wav) ----------------

data class WRow(var s: Int, var e: Int, val text: String)
data class LRow(val w0: Int, val w1: Int, var s: Int, var e: Int, val text: String)

@Composable
fun TuneScreen(ctx: Context, jobId: String, go: (Scr) -> Unit) {
    val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
    val words = remember { mutableStateListOf<WRow>() }
    val lines = remember { mutableStateListOf<LRow>() }
    var sel by remember { mutableStateOf(0) }
    var ripple by remember { mutableStateOf(false) }
    var posMs by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var ver by remember { mutableStateOf(0) }
    var key by remember { mutableStateOf(0) }
    var vb by remember { mutableStateOf(loadVadBlocks(File(jobDir, "vad_blocks.txt"))) }
    val mp = remember { android.media.MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            try { if (mp.isPlaying) mp.stop() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
        }
    }

    LaunchedEffect(jobId) {
        val wl = ArrayList<WRow>()
        val f = File(jobDir, "align_out.tsv")
        if (f.exists()) f.readLines().forEach { ln ->
            val p = ln.split("\t")
            if (p.size >= 4) wl.add(WRow(p[2].toInt(), p[3].toInt(), p.getOrElse(1) { "" }))
        }
        val ll = ArrayList<LRow>()
        val lf = File(jobDir, "lines.tsv")
        if (lf.exists()) lf.readLines().forEach { ln ->
            val p = ln.split("\t")
            if (p.size >= 6) ll.add(LRow(p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5]))
        }
        words.clear(); words.addAll(wl)
        lines.clear(); lines.addAll(ll)
        try {
            val kf = File(jobDir, "key.txt")
            if (kf.exists()) key = kf.readText().trim().toIntOrNull() ?: 0
        } catch (_: Exception) {}
        try {
            val mix = File(jobDir, "work/mix44.wav")
            if (mix.exists()) { mp.setDataSource(mix.absolutePath); mp.prepare() }
        } catch (_: Exception) {}
    }

    LaunchedEffect(playing) {
        while (playing) {
            posMs = try { mp.currentPosition } catch (_: Exception) { 0 }
            delay(100)
        }
    }

    fun applyDelta(delta: Int) {
        if (lines.isEmpty()) return
        val i1 = if (ripple) lines.size - 1 else sel
        for (li in sel..i1) {
            if (li >= lines.size) break
            val L = lines[li]
            for (wi in L.w0 until L.w1) {
                if (wi >= words.size) break
                words[wi].s += delta; words[wi].e += delta
                if (words[wi].s < 0) words[wi].s = 0
                if (words[wi].e < words[wi].s) words[wi].e = words[wi].s
            }
            L.s += delta; L.e += delta
            if (L.s < 0) L.s = 0
            if (L.e < L.s) L.e = L.s
            if (li > 0) {
                val P = lines[li - 1]
                val lw = P.w1 - 1
                if (lw >= 0 && lw < words.size && words[lw].e > L.s) words[lw].e = L.s
            }
        }
        ver++
    }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("字幕微調 $jobId", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text("pos=${posMs}ms lines=${lines.size} sel=$sel v=$ver")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                try {
                    if (mp.isPlaying) { mp.pause(); playing = false } else { mp.start(); playing = true }
                } catch (_: Exception) {}
            }) { Text(if (playing) "⏸ 暫停" else "▶ 播原聲") }
            Button(onClick = {
                if (lines.isNotEmpty()) applyDelta((posMs - 150) - lines[sel].s)
            }) { Text("🎯 唱到即按") }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Button(onClick = { if (lines.isNotEmpty()) applyDelta(-200) }) { Text("-0.2s") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { if (lines.isNotEmpty()) applyDelta(200) }) { Text("+0.2s") }
            Spacer(Modifier.width(6.dp))
            Checkbox(checked = ripple, onCheckedChange = { ripple = it })
            Text("Ripple")
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Key ")
            Button(onClick = { if (key > -12) key -= 1 }) { Text("−1") }
            Spacer(Modifier.width(6.dp))
            Text(if (key > 0) "+$key" else "$key")
            Spacer(Modifier.width(6.dp))
            Button(onClick = { if (key < 12) key += 1 }) { Text("+1") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { key = 0 }) { Text("重設") }
        }
        Spacer(Modifier.height(8.dp))
        lines.forEachIndexed { i, L ->
            val dur = L.e - L.s
            val cps = if (dur > 0) L.text.length * 1000.0 / dur else 999.0
            val flag = dur < 400 || cps > 10.0
            val col = when {
                i == sel -> androidx.compose.ui.graphics.Color(0xFF1565C0)
                flag -> androidx.compose.ui.graphics.Color.Red
                else -> androidx.compose.ui.graphics.Color.Unspecified
            }
            val mark = if (flag) " ⚠" else ""
            Text("$i: [${L.s}–${L.e}] ${L.text}$mark",
                color = col,
                modifier = Modifier.fillMaxWidth().clickable { sel = i }.padding(vertical = 4.dp))
        }
        val vbf = File(jobDir, "vad_blocks.txt")
        if (vb.size >= 2) {
            Spacer(Modifier.height(8.dp))
            Text("VAD 邊界（每下 ±0.5s）", style = MaterialTheme.typography.titleSmall)
            for (i in 0 until vb.size - 1) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("切點 $i: ${vb[i].second / 1000.0} s  ")
                    Button(onClick = { vb = adjustVb(vb, i, -500) }) { Text("−0.5") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { vb = adjustVb(vb, i, 500) }) { Text("+0.5") }
                }
            }
            Button(onClick = {
                vbf.writeText(vb.joinToString("") { "${it.first} ${it.second}\n" })
                File(jobDir, "realign.txt").writeText("1")
                val oi = Intent(ctx, JobOrchestrator::class.java)
                oi.putExtra("job", jobId)
                ctx.startForegroundService(oi)
                go(Scr.Progress(jobId))
            }) { Text("套用 VAD 邊界＋重新對齊") }
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = {
            val sb = StringBuilder()
            words.forEachIndexed { i, w ->
                sb.append(i).append('\t').append(w.text).append('\t').append(w.s).append('\t').append(w.e).append('\n')
            }
            File(jobDir, "align_out.tsv").writeText(sb.toString())
            val lb = StringBuilder()
            lines.forEachIndexed { i, L ->
                lb.append(i).append('\t').append(L.w0).append('\t').append(L.w1).append('\t')
                    .append(L.s).append('\t').append(L.e).append('\t').append(L.text).append('\n')
            }
            File(jobDir, "lines.tsv").writeText(lb.toString())
            File(jobDir, "key.txt").writeText(key.toString())
            val oi = Intent(ctx, JobOrchestrator::class.java)
            oi.putExtra("job", jobId)
            ctx.startForegroundService(oi)
            go(Scr.Progress(jobId))
        }) { Text("儲存並重燒") }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { go(Scr.Result(jobId)) }) { Text("返回") }
    }
}

fun loadVadBlocks(f: File): List<Pair<Int, Int>> = try {
    if (!f.exists()) emptyList() else f.readLines().mapNotNull { ln ->
        val t = ln.trim().split(Regex("\\s+"))
        if (t.size >= 2) try { Pair(t[0].toInt(), t[1].toInt()) } catch (_: Throwable) { null } else null
    }
} catch (_: Throwable) { emptyList() }

fun adjustVb(vb: List<Pair<Int, Int>>, i: Int, d: Int): List<Pair<Int, Int>> {
    val out = vb.toMutableList()
    val a = out[i]
    val b = out[i + 1]
    val nb = (a.second + d).coerceIn(2000, b.second - 2000)
    out[i] = Pair(a.first, nb)
    out[i + 1] = Pair(nb, b.second)
    return out
}

data class LrcHit(val track: String, val artist: String, val dur: Int, val synced: String)

const val LICENSES = """本 App 使用以下開源元件（全部原封不動使用，除另有註明）：

• Qwen3-ForcedAligner-0.6B — Apache-2.0
• Qwen3 ASR 分詞 / BPE 詞表 — Apache-2.0
• demucs.cpp — MIT
• ONNX Runtime — MIT
• Silero VAD — MIT
• Signalsmith Stretch / signalsmith-linear — MIT
• JTransforms — BSD-2-Clause
• libopenh264 — BSD-2-Clause
• FFmpegKitNext / FFmpeg — LGPL-2.1（未修改；源碼 https://github.com/arthenica/ffmpeg-kit-next）
• Noto Sans CJK — SIL Open Font License 1.1
• AndroidX / Jetpack Compose / Kotlin — Apache-2.0

詳細授權條文見各專案原始倉庫。"""

fun lrclibSearch(q: String): List<LrcHit> {
    val u = java.net.URL("https://lrclib.net/api/search?q=" + java.net.URLEncoder.encode(q, "UTF-8"))
    val c = (u.openConnection() as java.net.HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("User-Agent", "KtvApp/0.1")
    }
    val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    val arr = org.json.JSONArray(body)
    val out = ArrayList<LrcHit>()
    for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        val syn = o.optString("syncedLyrics", "")
        if (syn.isBlank()) continue
        out.add(LrcHit(o.optString("trackName"), o.optString("artistName"), o.optInt("duration"), syn))
        if (out.size >= 5) break
    }
    return out
}

// ---------------- FR-15 Library (all jobs + search + CSV/HTML export) ----------------

fun libRows(ctx: Context): List<Triple<String, String, String>> {
    val dir = File(ctx.filesDir, "jobs")
    val ds = dir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
    return ds.map { d ->
        val st = readStage(d) ?: "NEW"
        val nm = try { File(d, "name.txt").let { if (it.exists()) it.readText().trim() else "" } } catch (_: Throwable) { "" }
        Triple(d.name, nm, st)
    }.sortedByDescending { File(dir, it.first).lastModified() }
}

fun escHtml(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

fun exportLibrary(ctx: Context, ext: String): File {
    val rows = libRows(ctx)
    val outDir = File(ctx.filesDir, "exports").apply { mkdirs() }
    val f = File(outDir, "KTV_library_" + System.currentTimeMillis() + "." + ext)
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
    if (ext == "csv") {
        val sb = StringBuilder("jobId,name,stage,modified,out_bytes\n")
        for ((id, nm, st) in rows) {
            val d = File(File(ctx.filesDir, "jobs"), id)
            val out = File(d, "out.mp4")
            val olen = if (out.exists()) out.length() else 0L
            sb.append(id).append(',').append('"').append(nm.replace("\"", "\"\"")).append('"').append(',')
                .append(st).append(',').append(fmt.format(java.util.Date(d.lastModified()))).append(',').append(olen).append('\n')
        }
        f.writeText(sb.toString())
    } else {
        val sb = StringBuilder()
        sb.append("<!doctype html><meta charset='utf-8'><title>KTV Library</title>")
        sb.append("<style>body{font-family:sans-serif}table{border-collapse:collapse}td,th{border:1px solid #999;padding:4px 8px}</style>")
        sb.append("<h2>KTV Library</h2><input id='q' placeholder='search' oninput=\"for(const r of document.querySelectorAll('#t tr')) r.style.display = r.innerText.toLowerCase().includes(this.value.toLowerCase()) ? '' : 'none'\">")
        sb.append("<table id='t'><tr><th>jobId</th><th>name</th><th>stage</th><th>modified</th><th>size MB</th></tr>")
        for ((id, nm, st) in rows) {
            val d = File(File(ctx.filesDir, "jobs"), id)
            val out = File(d, "out.mp4")
            val mb = if (out.exists()) String.format(java.util.Locale.US, "%.1f", out.length() / 1048576.0) else "-"
            sb.append("<tr><td>").append(id).append("</td><td>").append(escHtml(nm)).append("</td><td>").append(st)
                .append("</td><td>").append(fmt.format(java.util.Date(d.lastModified()))).append("</td><td>").append(mb).append("</td></tr>")
        }
        sb.append("</table>")
        f.writeText(sb.toString())
    }
    return f
}

fun shareLibFile(ctx: Context, f: File, mime: String) {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    val i = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(i, "分享"))
}

@Composable
fun LibraryScreen(ctx: Context, go: (Scr) -> Unit) {
    var query by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val all = libRows(ctx)
    val rows = all.filter { query.isBlank() || it.first.contains(query, true) || it.second.contains(query, true) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("📚 曲庫（${rows.size}/${all.size}）", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("搜尋 jobId / 檔名") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { exportLibrary(ctx, "csv") } }
                    r.onSuccess { f -> msg = "匯出: " + f.name; try { shareLibFile(ctx, f, "text/csv") } catch (e: Exception) { msg = "分享失敗: " + e.message } }
                        .onFailure { msg = "匯出失敗: " + it.message }
                }
            }) { Text("匯出 CSV") }
            Button(onClick = {
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { exportLibrary(ctx, "html") } }
                    r.onSuccess { f -> msg = "匯出: " + f.name; try { shareLibFile(ctx, f, "text/html") } catch (e: Exception) { msg = "分享失敗: " + e.message } }
                        .onFailure { msg = "匯出失敗: " + it.message }
                }
            }) { Text("匯出 HTML") }
        }
        if (msg.isNotEmpty()) Text(msg)
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) Text("（冇 job）")
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().clickable {
                if (r.third == "RENDERED") go(Scr.Result(r.first)) else go(Scr.Progress(r.first))
            }.padding(vertical = 6.dp)) {
                Text("${r.first} — ${r.second.ifBlank { "（冇檔名）" }} — ${stageLabel(r.third)}", modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Home) }) { Text("返回") }
    }
}

// ---------------- FR-17 Settings (storage stats + clear exports / finished jobs) ----------------

fun dirSize(f: File): Long = if (!f.exists()) 0L else if (f.isFile) f.length() else (f.listFiles()?.sumOf { dirSize(it) } ?: 0L)

fun fmtSize(b: Long): String = when {
    b >= 1073741824L -> String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0)
    b >= 1048576L -> String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0)
    b >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", b / 1024.0)
    else -> "$b B"
}

@Composable
fun SettingsScreen(ctx: Context, go: (Scr) -> Unit) {
    var msg by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val jobsDir = File(ctx.filesDir, "jobs")
    val expDir = File(ctx.filesDir, "exports")
    val modDir = File(ctx.filesDir, "models")
    val sizes = remember(refresh) { longArrayOf(dirSize(jobsDir), dirSize(expDir), dirSize(modDir)) }
    val jobsCount = remember(refresh) { jobsDir.listFiles()?.count { it.isDirectory } ?: 0 }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("⚙️ 設定", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text("App: ${ctx.packageName}　版本 0.1.0")
        Spacer(Modifier.height(4.dp))
        Text("Jobs: ${fmtSize(sizes[0])}（$jobsCount 個）")
        Text("Exports: ${fmtSize(sizes[1])}")
        Text("Models: ${fmtSize(sizes[2])}")
        Text("可用空間: ${fmtSize(ctx.filesDir.usableSpace)}")
        if (msg.isNotEmpty()) Text(msg)
        Spacer(Modifier.height(10.dp))
        Button(onClick = {
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    var c = 0
                    expDir.listFiles()?.forEach { if (it.delete()) c++ }
                    c
                }
                msg = "已清除 exports：$n 個檔"
                refresh++
            }
        }) { Text("清除 exports") }
        Spacer(Modifier.height(6.dp))
        Button(onClick = {
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    var c = 0
                    jobsDir.listFiles()?.forEach { d ->
                        val st = readStage(d)
                        if (d.isDirectory && (st == "RENDERED" || st?.startsWith("FAILED") == true)) {
                            if (d.deleteRecursively()) c++
                        }
                    }
                    c
                }
                msg = "已刪除已完成 jobs：$n 個"
                refresh++
            }
        }) { Text("刪除已完成 jobs（清內部儲存）") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { go(Scr.Home) }) { Text("返回") }
    }
}
