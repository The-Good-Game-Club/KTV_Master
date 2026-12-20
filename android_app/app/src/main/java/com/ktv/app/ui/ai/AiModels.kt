package com.ktv.app.ui.ai

data class SkillLimits(
    val maxOps: Int = 20,
    val maxSingleShiftMs: Int = 15_000,
    val maxRippleShiftMs: Int = 10_000,
    val maxLineDurationMs: Int = 30_000,
    val minWordDurationMs: Int = 80,
    val maxTextLenPerLine: Int = 120,
    val maxWordsContext: Int = 450,
)

data class AiSkillBundle(
    val skillId: String,
    val version: String,
    val schemaVersion: Int,
    val systemPrompt: String,
    val examplesBlock: String,
    val limits: SkillLimits,
)

data class AiWordRow(
    var s: Int,
    var e: Int,
    var text: String,
)

data class AiLineRow(
    val rawLineIdx: Int, // 0-based index into lyrics.txt / trans.txt (from lines.tsv col 0)
    val displayNum: Int, // 1-based line number shown to user & LLM
    var w0: Int,
    var w1: Int,
    var s: Int,
    var e: Int,
    var text: String,
    var trans: String,
)

data class JobAiContext(
    val jobId: String,
    val displayName: String,
    val lang: String,
    val durationMs: Int,
    val keyShift: Int,
    val origKey: String,
    val vocalRange: String,
    val rawLyricsLines: List<String>,
    val rawTransLines: List<String>,
    val hasTransFile: Boolean,
    val words: List<AiWordRow>,
    val lines: List<AiLineRow>,
)

sealed class PatchOp {
    data class ShiftLine(val line: Int, val deltaMs: Int) : PatchOp()
    data class SetLineTime(val line: Int, val startMs: Int, val endMs: Int) : PatchOp()
    data class ShiftFromLine(val fromLine: Int, val deltaMs: Int) : PatchOp()
    data class ShiftRange(val fromLine: Int, val toLine: Int, val deltaMs: Int) : PatchOp()
    data class SetWordTime(val line: Int, val wordIndex: Int, val startMs: Int, val endMs: Int) : PatchOp()
    data class ReplaceLineText(val line: Int, val newText: String) : PatchOp()
    data class ReplaceTranslation(val line: Int, val newTrans: String) : PatchOp()
}

enum class AiResponseStatus { OK, NEEDS_CLARIFICATION, UNSUPPORTED }

data class ParsedAiPatch(
    val schemaVersion: Int,
    val status: AiResponseStatus,
    val explanation: String,
    val ops: List<PatchOp>,
)

enum class DiffKind { TIMING, TEXT, TRANSLATION }

data class PatchDiffItem(
    val lineNumber: Int,
    val kind: DiffKind,
    val oldStartMs: Int,
    val oldEndMs: Int,
    val newStartMs: Int,
    val newEndMs: Int,
    val oldText: String,
    val newText: String,
)

data class PreparedPatch(
    val explanation: String,
    val diffs: List<PatchDiffItem>,
    val updatedLyricsLines: List<String>,
    val updatedTransLines: List<String>,
    val lyricsChanged: Boolean,
    val transChanged: Boolean,
    val updatedWords: List<AiWordRow>,
    val updatedLines: List<AiLineRow>,
)

sealed class PatchPrepareResult {
    data class Ready(val patch: PreparedPatch) : PatchPrepareResult()
    data class Clarification(val message: String) : PatchPrepareResult()
    data class Invalid(val reason: String) : PatchPrepareResult()
}
