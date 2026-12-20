package com.ktv.app.ui.ai

import android.content.Context
import com.ktv.app.ModelRepository
import com.ktv.app.ui.state.JobRepository
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin AI fine-tune patch parser, validator, simulator, backup/undo & atomic applier.
 * Keeps lyrics.txt <-> align_out.tsv word-count synchronization 100% consistent with KtvPipeline.buildAss().
 */
object AiPatchEngine {

    fun loadJobAiContext(ctx: Context, jobId: String, fallbackUntitled: String): JobAiContext? {
        val dir = JobRepository.jobDir(ctx, jobId)
        val alignFile = File(dir, "align_out.tsv")
        val linesFile = File(dir, "lines.tsv")
        val lyricsFile = File(dir, "lyrics.txt")
        if (!alignFile.exists() || !linesFile.exists() || !lyricsFile.exists()) return null

        val rawLyrics = lyricsFile.readText(StandardCharsets.UTF_8).replace("\r", "").split("\n")
        val transFile = File(dir, "trans.txt")
        val hasTrans = transFile.exists()
        val rawTrans = if (hasTrans) {
            transFile.readText(StandardCharsets.UTF_8).replace("\r", "").split("\n")
        } else emptyList()

        val words = ArrayList<AiWordRow>()
        alignFile.readLines(StandardCharsets.UTF_8).forEach { ln ->
            if (ln.isBlank()) return@forEach
            val p = ln.split("\t")
            if (p.size >= 4) {
                val s = p[2].toIntOrNull() ?: 0
                val e = p[3].toIntOrNull() ?: s
                words.add(AiWordRow(s, e, p[1]))
            }
        }

        val lines = ArrayList<AiLineRow>()
        linesFile.readLines(StandardCharsets.UTF_8).forEach { ln ->
            if (ln.isBlank()) return@forEach
            val p = ln.split("\t")
            if (p.size >= 6) {
                val rawIdx = p[0].toIntOrNull() ?: lines.size
                val w0 = p[1].toIntOrNull() ?: 0
                val w1 = p[2].toIntOrNull() ?: w0
                val s = p[3].toIntOrNull() ?: 0
                val e = p[4].toIntOrNull() ?: s
                val trans = if (rawIdx in rawTrans.indices) rawTrans[rawIdx].trim() else ""
                lines.add(
                    AiLineRow(
                        rawLineIdx = rawIdx,
                        displayNum = lines.size + 1,
                        w0 = w0,
                        w1 = w1,
                        s = s,
                        e = e,
                        text = p[5],
                        trans = trans,
                    )
                )
            }
        }
        if (lines.isEmpty() || words.isEmpty()) return null

        val outFile = File(dir, "out.mp4")
        val srcFile = File(dir, "source.mp4")
        val mediaDur = when {
            outFile.exists() -> JobRepository.readVideoDimensionsAndDuration(outFile).first
            srcFile.exists() -> JobRepository.readVideoDimensionsAndDuration(srcFile).first
            else -> 0L
        }
        val maxWordEnd = words.maxOfOrNull { it.e } ?: 0
        val durMs = maxOf(mediaDur.toInt(), maxWordEnd + 2000, 1000)

        val analysis = JobRepository.readAnalysis(dir)
        return JobAiContext(
            jobId = jobId,
            displayName = JobRepository.readDisplayName(dir, fallbackUntitled),
            lang = JobRepository.readLang(dir),
            durationMs = durMs,
            keyShift = JobRepository.readPitch(dir),
            origKey = analysis?.key.orEmpty(),
            vocalRange = analysis?.range.orEmpty(),
            rawLyricsLines = rawLyrics,
            rawTransLines = rawTrans,
            hasTransFile = hasTrans,
            words = words,
            lines = lines,
        )
    }

    /**
     * Parses model text into ParsedAiPatch. Returns null on malformed JSON or unsupported schema.
     */
    fun parseLlmResponse(rawContent: String, limits: SkillLimits): ParsedAiPatch? {
        val cleaned = extractJsonObject(rawContent) ?: return null
        return try {
            val obj = JSONObject(cleaned)
            val sv = obj.optInt("schema_version", -1)
            if (sv != 1) return null
            val statusStr = obj.optString("status", "")
            val status = when (statusStr) {
                "ok" -> AiResponseStatus.OK
                "needs_clarification" -> AiResponseStatus.NEEDS_CLARIFICATION
                "unsupported" -> AiResponseStatus.UNSUPPORTED
                else -> return null
            }
            val explanation = obj.optString("explanation", "").trim()
            val opsArr = obj.optJSONArray("ops") ?: return null
            if (opsArr.length() > limits.maxOps) return null

            val ops = ArrayList<PatchOp>(opsArr.length())
            for (i in 0 until opsArr.length()) {
                val o = opsArr.optJSONObject(i) ?: return null
                val opName = o.optString("op", "")
                val parsed = when (opName) {
                    "shift_line" -> {
                        if (!o.has("line") || !o.has("delta_ms")) return null
                        PatchOp.ShiftLine(o.getInt("line"), o.getInt("delta_ms"))
                    }
                    "set_line_time" -> {
                        if (!o.has("line") || !o.has("start_ms") || !o.has("end_ms")) return null
                        PatchOp.SetLineTime(o.getInt("line"), o.getInt("start_ms"), o.getInt("end_ms"))
                    }
                    "shift_from_line" -> {
                        if (!o.has("from_line") || !o.has("delta_ms")) return null
                        PatchOp.ShiftFromLine(o.getInt("from_line"), o.getInt("delta_ms"))
                    }
                    "shift_range" -> {
                        if (!o.has("from_line") || !o.has("to_line") || !o.has("delta_ms")) return null
                        PatchOp.ShiftRange(o.getInt("from_line"), o.getInt("to_line"), o.getInt("delta_ms"))
                    }
                    "set_word_time" -> {
                        if (!o.has("line") || !o.has("word_index") || !o.has("start_ms") || !o.has("end_ms")) return null
                        PatchOp.SetWordTime(o.getInt("line"), o.getInt("word_index"), o.getInt("start_ms"), o.getInt("end_ms"))
                    }
                    "replace_line_text" -> {
                        if (!o.has("line") || !o.has("new_text")) return null
                        PatchOp.ReplaceLineText(o.getInt("line"), o.getString("new_text"))
                    }
                    "replace_translation" -> {
                        if (!o.has("line") || !o.has("new_trans")) return null
                        PatchOp.ReplaceTranslation(o.getInt("line"), o.getString("new_trans"))
                    }
                    else -> return null
                }
                ops.add(parsed)
            }
            ParsedAiPatch(sv, status, explanation, ops)
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractJsonObject(raw: String): String? {
        var s = raw.trim()
        // Strip markdown fences if present
        if (s.startsWith("```")) {
            val firstNl = s.indexOf('\n')
            if (firstNl > 0) s = s.substring(firstNl + 1)
            val lastFence = s.lastIndexOf("```")
            if (lastFence >= 0) s = s.substring(0, lastFence)
            s = s.trim()
        }
        val start = s.indexOf('{')
        val end = s.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return s.substring(start, end + 1)
    }

    /**
     * Validates all operations against safety caps and simulates them in memory without touching disk.
     */
    fun validateAndSimulate(
        ctx: Context,
        jobCtx: JobAiContext,
        parsed: ParsedAiPatch,
        limits: SkillLimits,
    ): PatchPrepareResult {
        if (parsed.status != AiResponseStatus.OK || parsed.ops.isEmpty()) {
            val msg = parsed.explanation.ifBlank { "No actionable changes proposed." }
            return PatchPrepareResult.Clarification(msg)
        }
        if (parsed.ops.size > limits.maxOps) {
            return PatchPrepareResult.Invalid("Too many edits (${parsed.ops.size} > ${limits.maxOps})")
        }

        val lineCount = jobCtx.lines.size
        val durMs = jobCtx.durationMs
        val needsKoDict = jobCtx.lang.equals("korean", ignoreCase = true) &&
            parsed.ops.any { it is PatchOp.ReplaceLineText }
        val koDict = if (needsKoDict) loadKoreanDict(ctx) else emptySet()

        // Pre-validate every operation before mutating clones
        for (op in parsed.ops) {
            when (op) {
                is PatchOp.ShiftLine -> {
                    if (op.line !in 1..lineCount) return PatchPrepareResult.Invalid("Line ${op.line} out of range (1..$lineCount)")
                    if (kotlin.math.abs(op.deltaMs) > limits.maxSingleShiftMs) {
                        return PatchPrepareResult.Invalid("Shift ${op.deltaMs}ms exceeds ±${limits.maxSingleShiftMs}ms")
                    }
                }
                is PatchOp.SetLineTime -> {
                    if (op.line !in 1..lineCount) return PatchPrepareResult.Invalid("Line ${op.line} out of range (1..$lineCount)")
                    if (op.startMs < 0 || op.endMs <= op.startMs || op.endMs > durMs) {
                        return PatchPrepareResult.Invalid("Line ${op.line} time [${op.startMs}..${op.endMs}] out of bounds (0..$durMs)")
                    }
                    if ((op.endMs - op.startMs) > limits.maxLineDurationMs) {
                        return PatchPrepareResult.Invalid("Line ${op.line} duration exceeds ${limits.maxLineDurationMs / 1000}s")
                    }
                }
                is PatchOp.ShiftFromLine -> {
                    if (op.fromLine !in 1..lineCount) return PatchPrepareResult.Invalid("from_line ${op.fromLine} out of range (1..$lineCount)")
                    if (kotlin.math.abs(op.deltaMs) > limits.maxRippleShiftMs) {
                        return PatchPrepareResult.Invalid("Ripple shift ${op.deltaMs}ms exceeds ±${limits.maxRippleShiftMs}ms")
                    }
                }
                is PatchOp.ShiftRange -> {
                    if (op.fromLine !in 1..lineCount || op.toLine !in 1..lineCount || op.fromLine > op.toLine) {
                        return PatchPrepareResult.Invalid("Range ${op.fromLine}..${op.toLine} out of bounds (1..$lineCount)")
                    }
                    if (kotlin.math.abs(op.deltaMs) > limits.maxRippleShiftMs) {
                        return PatchPrepareResult.Invalid("Range shift ${op.deltaMs}ms exceeds ±${limits.maxRippleShiftMs}ms")
                    }
                }
                is PatchOp.SetWordTime -> {
                    if (op.line !in 1..lineCount) return PatchPrepareResult.Invalid("Line ${op.line} out of range")
                    val L = jobCtx.lines[op.line - 1]
                    val wCount = L.w1 - L.w0
                    if (op.wordIndex !in 1..wCount) {
                        return PatchPrepareResult.Invalid("Word ${op.wordIndex} out of range on line ${op.line} (1..$wCount)")
                    }
                    if (op.startMs < 0 || op.endMs <= op.startMs || op.endMs > durMs) {
                        return PatchPrepareResult.Invalid("Word time [${op.startMs}..${op.endMs}] out of bounds")
                    }
                    if ((op.endMs - op.startMs) > limits.maxLineDurationMs) {
                        return PatchPrepareResult.Invalid("Word duration exceeds ${limits.maxLineDurationMs / 1000}s")
                    }
                }
                is PatchOp.ReplaceLineText -> {
                    if (op.line !in 1..lineCount) return PatchPrepareResult.Invalid("Line ${op.line} out of range (1..$lineCount)")
                    val cleanText = op.newText.trim()
                    if (cleanText.isEmpty() || cleanText.contains('\n') || cleanText.contains('\t')) {
                        return PatchPrepareResult.Invalid("Invalid lyric text on line ${op.line}")
                    }
                    if (cleanText.length > limits.maxTextLenPerLine) {
                        return PatchPrepareResult.Invalid("Lyric text too long on line ${op.line}")
                    }
                    val toks = splitWordsLite(cleanText, jobCtx.lang, koDict)
                    if (toks.isEmpty()) {
                        return PatchPrepareResult.Invalid("No alignable words in new text on line ${op.line}")
                    }
                }
                is PatchOp.ReplaceTranslation -> {
                    if (op.line !in 1..lineCount) return PatchPrepareResult.Invalid("Line ${op.line} out of range (1..$lineCount)")
                    if (op.newTrans.contains('\n') || op.newTrans.length > 160) {
                        return PatchPrepareResult.Invalid("Invalid translation on line ${op.line}")
                    }
                }
            }
        }

        // Deep-clone state for deterministic simulation
        val lyrics = jobCtx.rawLyricsLines.toMutableList()
        val trans = jobCtx.rawTransLines.toMutableList()
        val words = jobCtx.words.map { it.copy() }.toMutableList()
        val lines = jobCtx.lines.map { it.copy() }.toMutableList()
        var lyricsChanged = false
        var transChanged = false

        for (op in parsed.ops) {
            when (op) {
                is PatchOp.ShiftLine -> {
                    shiftLineRange(lines, words, op.line - 1, op.line - 1, op.deltaMs, durMs)
                }
                is PatchOp.ShiftFromLine -> {
                    shiftLineRange(lines, words, op.fromLine - 1, lines.lastIndex, op.deltaMs, durMs)
                }
                is PatchOp.ShiftRange -> {
                    shiftLineRange(lines, words, op.fromLine - 1, op.toLine - 1, op.deltaMs, durMs)
                }
                is PatchOp.SetLineTime -> {
                    val L = lines[op.line - 1]
                    val oldS = L.s
                    val oldE = L.e
                    val newS = op.startMs.coerceIn(0, durMs)
                    val newE = op.endMs.coerceIn(newS + limits.minWordDurationMs, durMs)
                    val oldSpan = (oldE - oldS).coerceAtLeast(1)
                    val newSpan = (newE - newS).coerceAtLeast(1)
                    val count = (L.w1 - L.w0).coerceAtLeast(1)
                    for (wi in L.w0 until L.w1) {
                        if (wi >= words.size) break
                        if (oldE > oldS) {
                            val relS = (words[wi].s - oldS).toDouble() / oldSpan
                            val relE = (words[wi].e - oldS).toDouble() / oldSpan
                            val ws = (newS + relS * newSpan).toInt().coerceIn(newS, newE)
                            val we = (newS + relE * newSpan).toInt().coerceIn(ws, newE)
                            words[wi].s = ws
                            words[wi].e = we
                        } else {
                            val idx = wi - L.w0
                            val ws = newS + (newSpan * idx / count)
                            val we = newS + (newSpan * (idx + 1) / count)
                            words[wi].s = ws
                            words[wi].e = we.coerceAtLeast(ws)
                        }
                    }
                    L.s = newS
                    L.e = newE
                }
                is PatchOp.SetWordTime -> {
                    val L = lines[op.line - 1]
                    val wi = L.w0 + (op.wordIndex - 1)
                    if (wi in words.indices) {
                        words[wi].s = op.startMs.coerceIn(0, durMs)
                        words[wi].e = op.endMs.coerceIn(words[wi].s, durMs)
                        recomputeLineBounds(L, words)
                    }
                }
                is PatchOp.ReplaceLineText -> {
                    val li = op.line - 1
                    val L = lines[li]
                    val newText = op.newText.trim()
                    val newTokens = splitWordsLite(newText, jobCtx.lang, koDict)
                    val oldCount = L.w1 - L.w0

                    if (L.rawLineIdx in lyrics.indices) {
                        lyrics[L.rawLineIdx] = newText
                        lyricsChanged = true
                    }
                    L.text = newText

                    if (newTokens.size == oldCount) {
                        for (j in 0 until oldCount) {
                            val wi = L.w0 + j
                            if (wi in words.indices) words[wi].text = newTokens[j]
                        }
                    } else {
                        // Replace [w0, w1) slice with proportional timestamps across [L.s, L.e]
                        val lineS = L.s.coerceIn(0, durMs)
                        val lineE = L.e.coerceAtLeast(lineS + newTokens.size * limits.minWordDurationMs)
                            .coerceAtMost(durMs)
                        val totalSpan = (lineE - lineS).coerceAtLeast(newTokens.size)
                        val weights = newTokens.map { it.codePointCount(0, it.length).coerceAtLeast(1) }
                        val sumW = weights.sum().coerceAtLeast(1)

                        val replacement = ArrayList<AiWordRow>(newTokens.size)
                        var acc = 0
                        for (j in newTokens.indices) {
                            val ws = lineS + (totalSpan.toLong() * acc / sumW).toInt()
                            acc += weights[j]
                            val we = lineS + (totalSpan.toLong() * acc / sumW).toInt()
                            replacement.add(AiWordRow(ws, we.coerceAtLeast(ws), newTokens[j]))
                        }
                        val safeW0 = L.w0.coerceIn(0, words.size)
                        val safeW1 = L.w1.coerceIn(safeW0, words.size)
                        words.subList(safeW0, safeW1).clear()
                        words.addAll(safeW0, replacement)

                        val deltaCount = replacement.size - (safeW1 - safeW0)
                        L.w1 = safeW0 + replacement.size
                        for (nextIdx in (li + 1) until lines.size) {
                            lines[nextIdx].w0 += deltaCount
                            lines[nextIdx].w1 += deltaCount
                        }
                        recomputeLineBounds(L, words)
                    }
                }
                is PatchOp.ReplaceTranslation -> {
                    val L = lines[op.line - 1]
                    val newTrans = op.newTrans.trim()
                    while (trans.size <= L.rawLineIdx) trans.add("")
                    trans[L.rawLineIdx] = newTrans
                    L.trans = newTrans
                    transChanged = true
                }
            }
        }

        // Enforce monotonic non-overlapping order globally (same safety guarantee as KtvPipeline & TuneScreen)
        enforceMonotonicity(words, lines, durMs)

        // Verify token-count invariant if lyrics.txt was edited
        if (lyricsChanged) {
            var expectedTotal = 0
            for (rawLn in lyrics) {
                expectedTotal += splitWordsLite(rawLn, jobCtx.lang, koDict).size
            }
            if (expectedTotal != words.size) {
                return PatchPrepareResult.Invalid("Word alignment count mismatch ($expectedTotal vs ${words.size})")
            }
        }

        // Build structured diffs comparing original lines vs simulated lines
        val diffs = ArrayList<PatchDiffItem>()
        for (i in lines.indices) {
            val orig = jobCtx.lines[i]
            val next = lines[i]
            if (orig.text != next.text) {
                diffs.add(
                    PatchDiffItem(
                        lineNumber = orig.displayNum,
                        kind = DiffKind.TEXT,
                        oldStartMs = orig.s,
                        oldEndMs = orig.e,
                        newStartMs = next.s,
                        newEndMs = next.e,
                        oldText = orig.text,
                        newText = next.text,
                    )
                )
            }
            if (orig.trans != next.trans) {
                diffs.add(
                    PatchDiffItem(
                        lineNumber = orig.displayNum,
                        kind = DiffKind.TRANSLATION,
                        oldStartMs = orig.s,
                        oldEndMs = orig.e,
                        newStartMs = next.s,
                        newEndMs = next.e,
                        oldText = orig.trans,
                        newText = next.trans,
                    )
                )
            }
            val wordsTimingChanged = (orig.s != next.s || orig.e != next.e) ||
                ((orig.w1 - orig.w0) == (next.w1 - next.w0) && (0 until (orig.w1 - orig.w0)).any { j ->
                    val ow = jobCtx.words.getOrNull(orig.w0 + j)
                    val nw = words.getOrNull(next.w0 + j)
                    ow != null && nw != null && (ow.s != nw.s || ow.e != nw.e)
                })
            if (wordsTimingChanged) {
                diffs.add(
                    PatchDiffItem(
                        lineNumber = orig.displayNum,
                        kind = DiffKind.TIMING,
                        oldStartMs = orig.s,
                        oldEndMs = orig.e,
                        newStartMs = next.s,
                        newEndMs = next.e,
                        oldText = next.text,
                        newText = next.text,
                    )
                )
            }
        }

        if (diffs.isEmpty()) {
            return PatchPrepareResult.Clarification(
                parsed.explanation.ifBlank { "No net changes were produced." }
            )
        }

        return PatchPrepareResult.Ready(
            PreparedPatch(
                explanation = parsed.explanation,
                diffs = diffs,
                updatedLyricsLines = lyrics,
                updatedTransLines = trans,
                lyricsChanged = lyricsChanged,
                transChanged = transChanged,
                updatedWords = words,
                updatedLines = lines,
            )
        )
    }

    private fun shiftLineRange(
        lines: MutableList<AiLineRow>,
        words: MutableList<AiWordRow>,
        fromIdx: Int,
        toIdx: Int,
        deltaMs: Int,
        durMs: Int,
    ) {
        for (li in fromIdx..toIdx) {
            val L = lines[li]
            for (wi in L.w0 until L.w1) {
                if (wi !in words.indices) break
                val ns = (words[wi].s + deltaMs).coerceIn(0, durMs)
                val ne = (words[wi].e + deltaMs).coerceIn(ns, durMs)
                words[wi].s = ns
                words[wi].e = ne
            }
            recomputeLineBounds(L, words)
        }
    }

    private fun recomputeLineBounds(L: AiLineRow, words: List<AiWordRow>) {
        if (L.w0 >= L.w1 || L.w0 !in words.indices) return
        val lastIdx = (L.w1 - 1).coerceAtMost(words.lastIndex)
        L.s = words[L.w0].s
        L.e = words[lastIdx].e.coerceAtLeast(L.s)
    }

    private fun enforceMonotonicity(words: MutableList<AiWordRow>, lines: MutableList<AiLineRow>, durMs: Int) {
        for (i in words.indices) {
            words[i].s = words[i].s.coerceIn(0, durMs)
            words[i].e = words[i].e.coerceIn(words[i].s, durMs)
            if (i > 0 && words[i].s < words[i - 1].e) {
                // Clamp previous word end if it overlaps next word start (like TuneScreen.applyDelta)
                if (words[i - 1].s <= words[i].s) {
                    words[i - 1].e = words[i].s
                } else {
                    words[i].s = words[i - 1].e
                    if (words[i].e < words[i].s) words[i].e = words[i].s
                }
            }
        }
        for (L in lines) recomputeLineBounds(L, words)
    }

    /**
     * Backups original files to jobDir/ai_history/rev_N/, atomically writes patched files,
     * clears accepted.txt, and keeps realign.txt absent so JobOrchestrator uses the fast re-burn path.
     */
    fun backupAndApply(
        ctx: Context,
        jobId: String,
        patch: PreparedPatch,
        userFeedback: String,
    ): Int {
        val dir = JobRepository.jobDir(ctx, jobId)
        val histRoot = File(dir, "ai_history").apply { mkdirs() }
        val nextRev = currentRevisionCount(dir)
        val revDir = File(histRoot, "rev_$nextRev").apply { mkdirs() }

        // 1. Backup originals
        listOf("lyrics.txt", "trans.txt", "align_out.tsv", "lines.tsv").forEach { name ->
            val src = File(dir, name)
            if (src.exists()) src.copyTo(File(revDir, name), overwrite = true)
        }
        val meta = JSONObject().apply {
            put("rev", nextRev)
            put("ts", System.currentTimeMillis())
            put("feedback", userFeedback.take(400))
            put("explanation", patch.explanation.take(400))
            put("diff_count", patch.diffs.size)
        }
        atomicWrite(File(revDir, "meta.json"), meta.toString())

        // 2. Write patched files atomically
        val alignSb = StringBuilder()
        patch.updatedWords.forEachIndexed { idx, w ->
            alignSb.append(idx).append('\t').append(w.text).append('\t')
                .append(w.s).append('\t').append(w.e).append('\n')
        }
        atomicWrite(File(dir, "align_out.tsv"), alignSb.toString())

        val linesSb = StringBuilder()
        patch.updatedLines.forEach { L ->
            linesSb.append(L.rawLineIdx).append('\t').append(L.w0).append('\t').append(L.w1).append('\t')
                .append(L.s).append('\t').append(L.e).append('\t').append(L.text).append('\n')
        }
        atomicWrite(File(dir, "lines.tsv"), linesSb.toString())

        if (patch.lyricsChanged) {
            atomicWrite(File(dir, "lyrics.txt"), patch.updatedLyricsLines.joinToString("\n"))
        }
        if (patch.transChanged) {
            atomicWrite(File(dir, "trans.txt"), patch.updatedTransLines.joinToString("\n"))
        }

        // 3. Reset acceptance & guarantee fast re-burn (no realign.txt)
        File(dir, "accepted.txt").delete()
        File(dir, "realign.txt").delete()
        return nextRev + 1
    }

    fun currentRevisionCount(jobDir: File): Int {
        val hist = File(jobDir, "ai_history")
        if (!hist.exists()) return 0
        return hist.listFiles()?.count { it.isDirectory && it.name.startsWith("rev_") } ?: 0
    }

    /** Restores the latest backup from ai_history/rev_N and deletes accepted.txt so caller can re-burn. */
    fun restoreLastBackup(ctx: Context, jobId: String): Boolean {
        val dir = JobRepository.jobDir(ctx, jobId)
        val hist = File(dir, "ai_history")
        if (!hist.exists()) return false
        val latest = hist.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("rev_") }
            ?.maxByOrNull { it.name.removePrefix("rev_").toIntOrNull() ?: -1 }
            ?: return false

        listOf("lyrics.txt", "trans.txt", "align_out.tsv", "lines.tsv").forEach { name ->
            val bak = File(latest, name)
            if (bak.exists()) {
                atomicWrite(File(dir, name), bak.readText(StandardCharsets.UTF_8))
            }
        }
        latest.deleteRecursively()
        File(dir, "accepted.txt").delete()
        File(dir, "realign.txt").delete()
        return true
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(content, StandardCharsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(content, StandardCharsets.UTF_8)
            tmp.delete()
        }
    }

    // ---------------- Lightweight splitWords matching AlignerTokenizer.java ----------------

    private fun loadKoreanDict(ctx: Context): Set<String> {
        return try {
            val modelsRoot = ModelRepository.root(ctx) ?: return emptySet()
            val dictFile = File(ModelRepository.alignDir(modelsRoot), "tok/korean_dict.txt")
            if (!dictFile.exists()) return emptySet()
            dictFile.readLines(StandardCharsets.UTF_8).filterTo(HashSet(30_000)) { it.isNotEmpty() }
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun isCjk(cp: Int): Boolean =
        (cp in 0x4E00..0x9FFF) || (cp in 0x3400..0x4DBF) ||
            (cp in 0x20000..0x2A6DF) || (cp in 0x2A700..0x2B73F) ||
            (cp in 0x2B740..0x2B81F) || (cp in 0x2B820..0x2CEAF) ||
            (cp in 0xF900..0xFAFF)

    private fun cleanToken(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == '\''.code || Character.isLetterOrDigit(cp)) sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    /** Exact Kotlin port of AlignerTokenizer.splitWords(text, lang). */
    fun splitWordsLite(text: String, lang: String, koDict: Set<String> = emptySet()): List<String> {
        val out = ArrayList<String>()
        val t0 = text.trim()
        if (t0.isEmpty()) return out
        val segs = t0.split(Regex("\\s+"))
        if (lang.equals("korean", ignoreCase = true)) {
            for (seg in segs) {
                if (seg.length <= 2) {
                    val c = cleanToken(seg)
                    if (c.isNotEmpty()) out.add(c)
                    continue
                }
                var bestE = 1
                var bestScore = -1
                for (e in 2..seg.length) {
                    val sc = if (koDict.contains(seg.substring(0, e))) 1 else 0
                    if (sc > bestScore || (sc == bestScore && e > bestE)) {
                        bestScore = sc
                        bestE = e
                    }
                }
                val l = cleanToken(seg.substring(0, bestE))
                if (l.isNotEmpty()) out.add(l)
                val r = cleanToken(seg.substring(bestE))
                if (r.isNotEmpty()) out.add(r)
            }
            return out
        }
        for (seg in segs) {
            val s = cleanToken(seg)
            if (s.isEmpty()) continue
            val buf = StringBuilder()
            var i = 0
            while (i < s.length) {
                val cp = s.codePointAt(i)
                val cl = Character.charCount(cp)
                if (isCjk(cp)) {
                    if (buf.isNotEmpty()) {
                        out.add(buf.toString())
                        buf.setLength(0)
                    }
                    out.add(s.substring(i, i + cl))
                } else {
                    buf.appendCodePoint(cp)
                }
                i += cl
            }
            if (buf.isNotEmpty()) out.add(buf.toString())
        }
        return out
    }
}
