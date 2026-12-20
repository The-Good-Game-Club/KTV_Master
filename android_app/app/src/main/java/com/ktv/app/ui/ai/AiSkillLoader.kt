package com.ktv.app.ui.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AiSkillLoader {
    private const val SKILL_DIR = "ai_skills/ktv_finetune_v1"

    fun load(ctx: Context): AiSkillBundle {
        val am = ctx.assets
        val manifestRaw = am.open("$SKILL_DIR/manifest.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val sysRaw = am.open("$SKILL_DIR/system_prompt.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val exRaw = am.open("$SKILL_DIR/examples.json").bufferedReader(Charsets.UTF_8).use { it.readText() }

        val m = JSONObject(manifestRaw)
        val lim = m.optJSONObject("limits")
        val limits = SkillLimits(
            maxOps = lim?.optInt("max_ops", 20) ?: 20,
            maxSingleShiftMs = lim?.optInt("max_single_shift_ms", 15_000) ?: 15_000,
            maxRippleShiftMs = lim?.optInt("max_ripple_shift_ms", 10_000) ?: 10_000,
            maxLineDurationMs = lim?.optInt("max_line_duration_ms", 30_000) ?: 30_000,
            minWordDurationMs = lim?.optInt("min_word_duration_ms", 80) ?: 80,
            maxTextLenPerLine = lim?.optInt("max_text_len_per_line", 120) ?: 120,
            maxWordsContext = lim?.optInt("max_words_context", 450) ?: 450,
        )

        val exSb = StringBuilder()
        val arr = JSONArray(exRaw)
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            exSb.append("Example ").append(i + 1).append(":\n")
            exSb.append("Feedback: ").append(item.optString("user_feedback")).append('\n')
            exSb.append("JSON: ").append(item.getJSONObject("response").toString()).append("\n\n")
        }

        val fullSystem = buildString {
            append(sysRaw.trim())
            append("\n\nFEW-SHOT EXAMPLES:\n")
            append(exSb.toString().trim())
        }

        return AiSkillBundle(
            skillId = m.optString("skill_id", "ktv_finetune"),
            version = m.optString("version", "1.0.0"),
            schemaVersion = m.optInt("schema_version", 1),
            systemPrompt = fullSystem,
            examplesBlock = exSb.toString(),
            limits = limits,
        )
    }

    fun buildUserMessage(jobCtx: JobAiContext, userFeedback: String, limits: SkillLimits): String {
        val sb = StringBuilder()
        sb.append("<SONG_DATA>\n")
        sb.append("song=").append(jobCtx.displayName.replace("\n", " "))
            .append(" | lang=").append(jobCtx.lang.ifBlank { "Unknown" })
            .append(" | duration_ms=").append(jobCtx.durationMs)
            .append(" | lines=").append(jobCtx.lines.size)
            .append(" | words=").append(jobCtx.words.size)
        if (jobCtx.origKey.isNotEmpty()) sb.append(" | key=").append(jobCtx.origKey)
        if (jobCtx.vocalRange.isNotEmpty()) sb.append(" | range=").append(jobCtx.vocalRange)
        sb.append(" | pitch=").append(jobCtx.keyShift).append('\n')

        sb.append("\n# LINES (1-based: L#|start_ms-end_ms|text[||trans][|WARN])\n")
        val flaggedLines = HashSet<Int>()
        for (L in jobCtx.lines) {
            val dur = L.e - L.s
            val cps = if (dur > 0) L.text.length * 1000.0 / dur else 999.0
            val warn = dur < 400 || cps > 10.0
            if (warn) flaggedLines.add(L.displayNum)
            sb.append(L.displayNum).append('|')
                .append(L.s).append('-').append(L.e).append('|')
                .append(L.text)
            if (L.trans.isNotBlank()) sb.append("||").append(L.trans)
            if (warn) sb.append("|WARN")
            sb.append('\n')
        }

        // Include word timings: all if within context budget, otherwise selectively around mentioned/flagged lines
        val includeAllWords = jobCtx.words.size <= limits.maxWordsContext
        val selectedWordLines = if (includeAllWords) {
            jobCtx.lines.map { it.displayNum }.toSet()
        } else {
            selectRelevantLines(jobCtx.lines, userFeedback, flaggedLines)
        }
        if (selectedWordLines.isNotEmpty()) {
            sb.append("\n# WORDS (1-based within line: idx:text(s-e))\n")
            for (L in jobCtx.lines) {
                if (L.displayNum !in selectedWordLines) continue
                sb.append('L').append(L.displayNum).append(": ")
                for (wi in L.w0 until L.w1) {
                    if (wi >= jobCtx.words.size) break
                    val w = jobCtx.words[wi]
                    if (wi > L.w0) sb.append(' ')
                    sb.append(wi - L.w0 + 1).append(':').append(w.text)
                        .append('(').append(w.s).append('-').append(w.e).append(')')
                }
                sb.append('\n')
            }
        }
        sb.append("</SONG_DATA>\n\n")
        sb.append("<USER_FEEDBACK>\n")
        sb.append(userFeedback.trim())
        sb.append("\n</USER_FEEDBACK>")
        return sb.toString()
    }

    private fun selectRelevantLines(
        lines: List<AiLineRow>,
        feedback: String,
        flagged: Set<Int>,
    ): Set<Int> {
        val out = HashSet<Int>(flagged)
        // Extract any explicit numbers mentioned in feedback (e.g. "第14句", "line 5")
        for (m in Regex("\\d+").findAll(feedback)) {
            val n = m.value.toIntOrNull() ?: continue
            if (n in 1..lines.size) {
                for (d in -2..2) {
                    val t = n + d
                    if (t in 1..lines.size) out.add(t)
                }
            }
        }
        // Match short substrings from lyrics if present
        for (L in lines) {
            val clean = L.text.trim()
            if (clean.length >= 3 && feedback.contains(clean, ignoreCase = true)) {
                out.add(L.displayNum)
            }
        }
        // Cap to avoid exceeding token budget
        return if (out.size <= 16) out else out.take(16).toSet()
    }
}
