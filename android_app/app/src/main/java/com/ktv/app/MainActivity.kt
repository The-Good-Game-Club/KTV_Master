package com.ktv.app

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ktv.app.ui.screens.HomeScreen
import com.ktv.app.ui.screens.LibraryScreen
import com.ktv.app.ui.screens.NewJobScreen
import com.ktv.app.ui.screens.OnboardingScreen
import com.ktv.app.ui.screens.ProgressScreen
import com.ktv.app.ui.screens.ResultScreen
import com.ktv.app.ui.screens.SettingsScreen
import com.ktv.app.ui.screens.TuneScreen
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.AppPrefs
import com.ktv.app.ui.theme.KtvTheme
import com.ktv.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch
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

private val ScrSaver: Saver<Scr, List<String>> = Saver(
    save = { s ->
        when (s) {
            is Scr.Home -> listOf("Home")
            is Scr.Library -> listOf("Library")
            is Scr.Settings -> listOf("Settings")
            is Scr.NewJob -> listOf("NewJob", s.jobId)
            is Scr.Progress -> listOf("Progress", s.jobId)
            is Scr.Result -> listOf("Result", s.jobId)
            is Scr.Tune -> listOf("Tune", s.jobId)
        }
    },
    restore = { list ->
        val id = list.getOrNull(1).orEmpty()
        when (list.firstOrNull()) {
            "Library" -> Scr.Library
            "Settings" -> Scr.Settings
            "NewJob" -> if (id.isNotEmpty()) Scr.NewJob(id) else Scr.Home
            "Progress" -> if (id.isNotEmpty()) Scr.Progress(id) else Scr.Home
            "Result" -> if (id.isNotEmpty()) Scr.Result(id) else Scr.Home
            "Tune" -> if (id.isNotEmpty()) Scr.Tune(id) else Scr.Home
            else -> Scr.Home
        }
    },
)

fun readStage(jobDir: File): String? {
    val f = File(jobDir, "state.json")
    if (!f.exists()) return null
    val m = Regex("\"stage\"\\s*:\\s*\"([A-Z_]+)\"").find(f.readText()) ?: return null
    return m.groupValues[1]
}

class MainActivity : ComponentActivity() {
    private val pendingNav = mutableStateOf<Scr?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            try { File(getExternalFilesDir(null), "models").mkdirs() } catch (_: Exception) {}
        }

        var initial: Scr = Scr.Home
        var bypassOnboarding = false

        if (savedInstanceState == null) {
            val dbg = intent?.getStringExtra("job")
            if (dbg != null) {
                bypassOnboarding = true
                val jobDir = File(File(filesDir, "jobs"), dbg)
                jobDir.mkdirs()
                intent.getStringExtra("lyrics")?.let { File(jobDir, "lyrics.txt").writeText(it) }
                intent.getStringExtra("lang")?.let { File(jobDir, "lang.txt").writeText(it) }
                intent.getStringExtra("trans")?.let { File(jobDir, "trans.txt").writeText(it) }
                ActiveJobTracker.markStarted(this, dbg)
                val oi = Intent(this, JobOrchestrator::class.java)
                oi.putExtra("job", dbg)
                oi.putExtra("input", intent.getStringExtra("input"))
                startForegroundService(oi)
                initial = Scr.Progress(dbg)
            } else if (intent?.action == Intent.ACTION_SEND) {
                ingestSharedIntent(intent)?.let { sharedScr ->
                    bypassOnboarding = true
                    initial = sharedScr
                }
            }
        }

        setContent {
            val ctx = LocalContext.current
            var themeMode by remember { mutableStateOf(AppPrefs.getThemeMode(ctx)) }
            KtvTheme(themeMode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App(
                        initial = initial,
                        bypassOnboarding = bypassOnboarding,
                        pendingNav = pendingNav.value,
                        onConsumePendingNav = { pendingNav.value = null },
                        themeMode = themeMode,
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            AppPrefs.setThemeMode(ctx, mode)
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_SEND) {
            setIntent(intent)
            ingestSharedIntent(intent)?.let { sharedScr ->
                pendingNav.value = sharedScr
            }
        }
    }

    private fun ingestSharedIntent(intent: Intent): Scr? {
        return try {
            val shared: android.net.Uri? = intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            if (shared != null) {
                val jobId = "s" + System.currentTimeMillis()
                val jobDir = File(File(filesDir, "jobs"), jobId)
                jobDir.mkdirs()
                val appCtx = applicationContext
                Thread {
                    try {
                        appCtx.contentResolver.openInputStream(shared)?.use { inp ->
                            File(jobDir, "source.mp4").outputStream().use { out -> inp.copyTo(out) }
                        }
                        queryDisplayName(appCtx, shared)?.let { File(jobDir, "name.txt").writeText(it) }
                        android.util.Log.i("KTV_PIPE", "share copy ok " + File(jobDir, "source.mp4").length())
                    } catch (t: Throwable) {
                        android.util.Log.w("KTV_PIPE", "share copy err " + t)
                    }
                }.start()
                Scr.NewJob(jobId)
            } else null
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
fun App(
    initial: Scr = Scr.Home,
    bypassOnboarding: Boolean = false,
    pendingNav: Scr? = null,
    onConsumePendingNav: () -> Unit = {},
    themeMode: ThemeMode = ThemeMode.DARK,
    onThemeModeChange: (ThemeMode) -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showOnboarding by rememberSaveable {
        mutableStateOf(!bypassOnboarding && !AppPrefs.isOnboardingDone(ctx))
    }
    var scr by rememberSaveable(stateSaver = ScrSaver) { mutableStateOf(initial) }
    var lastTab by rememberSaveable { mutableStateOf("Home") }

    LaunchedEffect(pendingNav) {
        if (pendingNav != null) {
            showOnboarding = false
            scr = pendingNav
            onConsumePendingNav()
        }
    }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun navigate(target: Scr) {
        if (target is Scr.Home) lastTab = "Home"
        if (target is Scr.Library) lastTab = "Library"
        scr = target
    }

    if (showOnboarding) {
        OnboardingScreen(
            ctx = ctx,
            onDone = { showOnboarding = false },
        )
        return
    }

    val isTopLevel = scr is Scr.Home || scr is Scr.Library || scr is Scr.Settings

    if (scr is Scr.Library || scr is Scr.Settings) {
        BackHandler { navigate(Scr.Home) }
    }

    if (isTopLevel) {
        val cs = MaterialTheme.colorScheme
        Scaffold(
            containerColor = cs.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar(
                    containerColor = cs.surface,
                    tonalElevation = 0.dp,
                ) {
                    val navItemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = cs.primary,
                        selectedTextColor = cs.primary,
                        indicatorColor = cs.primaryContainer,
                        unselectedIconColor = cs.onSurfaceVariant,
                        unselectedTextColor = cs.onSurfaceVariant,
                    )
                    NavigationBarItem(
                        selected = scr is Scr.Home,
                        onClick = { navigate(Scr.Home) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_home),
                                contentDescription = stringResource(R.string.nav_home),
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        label = { Text(stringResource(R.string.nav_home)) },
                        colors = navItemColors,
                    )
                    NavigationBarItem(
                        selected = scr is Scr.Library,
                        onClick = { navigate(Scr.Library) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_library),
                                contentDescription = stringResource(R.string.nav_library),
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        label = { Text(stringResource(R.string.nav_library)) },
                        colors = navItemColors,
                    )
                    NavigationBarItem(
                        selected = scr is Scr.Settings,
                        onClick = { navigate(Scr.Settings) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = stringResource(R.string.nav_settings),
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        label = { Text(stringResource(R.string.nav_settings)) },
                        colors = navItemColors,
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (scr) {
                    is Scr.Home -> HomeScreen(ctx = ctx, onShowMessage = ::showMessage, go = ::navigate)
                    is Scr.Library -> LibraryScreen(ctx = ctx, onShowMessage = ::showMessage, go = ::navigate)
                    is Scr.Settings -> SettingsScreen(
                        ctx = ctx,
                        themeMode = themeMode,
                        onThemeModeChange = onThemeModeChange,
                        onShowMessage = ::showMessage,
                    )
                    else -> Unit
                }
            }
        }
    } else {
        // Focused task screens own their own Scaffold/TopAppBar, with a shared Snackbar overlay
        Box(modifier = Modifier.fillMaxSize()) {
            when (val s = scr) {
                is Scr.NewJob -> NewJobScreen(
                    ctx = ctx,
                    jobId = s.jobId,
                    onShowMessage = ::showMessage,
                    go = ::navigate,
                )
                is Scr.Progress -> ProgressScreen(
                    ctx = ctx,
                    jobId = s.jobId,
                    onShowMessage = ::showMessage,
                    go = ::navigate,
                )
                is Scr.Result -> ResultScreen(
                    ctx = ctx,
                    jobId = s.jobId,
                    onBack = { navigate(if (lastTab == "Library") Scr.Library else Scr.Home) },
                    onShowMessage = ::showMessage,
                    go = ::navigate,
                )
                is Scr.Tune -> TuneScreen(
                    ctx = ctx,
                    jobId = s.jobId,
                    onShowMessage = ::showMessage,
                    go = ::navigate,
                )
                else -> Unit
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .padding(bottom = 84.dp),
            )
        }
    }
}

fun queryDisplayName(ctx: Context, uri: android.net.Uri): String? {
    return try {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Throwable) { null }
}

// ---------------- Subtitle tuning models & helpers ----------------

data class WRow(var s: Int, var e: Int, val text: String)
data class LRow(val w0: Int, val w1: Int, var s: Int, var e: Int, val text: String)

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

// ---------------- LRCLIB & Licenses ----------------

data class LrcHit(val track: String, val artist: String, val dur: Int, val synced: String)

const val LICENSES_LIST = """• Qwen3-ForcedAligner-0.6B — Apache-2.0
• Qwen3 ASR Tokenizer / BPE Vocabulary — Apache-2.0
• demucs.cpp — MIT
• ONNX Runtime — MIT
• Silero VAD — MIT
• Signalsmith Stretch / signalsmith-linear — MIT
• JTransforms — BSD-2-Clause
• libopenh264 — BSD-2-Clause
• FFmpegKitNext / FFmpeg — LGPL-2.1 (unmodified; source: https://github.com/arthenica/ffmpeg-kit-next)
• Noto Sans CJK — SIL Open Font License 1.1
• AndroidX / Jetpack Compose / Kotlin — Apache-2.0"""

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

// ---------------- FR-15 Library (all jobs + CSV/HTML export) ----------------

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
    ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.result_share_chooser)))
}

// ---------------- FR-17 Storage helpers ----------------

fun dirSize(f: File): Long = if (!f.exists()) 0L else if (f.isFile) f.length() else (f.listFiles()?.sumOf { dirSize(it) } ?: 0L)

fun fmtSize(b: Long): String = when {
    b >= 1073741824L -> String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0)
    b >= 1048576L -> String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0)
    b >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", b / 1024.0)
    else -> "$b B"
}
