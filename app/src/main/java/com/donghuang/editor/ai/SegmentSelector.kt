package com.donghuang.editor.ai

import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

enum class SegmentChannel { SWEET, FUNNY, STORY, TALENT, WHITE_BLACK }

data class Cue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val speakerLabel: String? = null
)

data class PickedSegment(
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
    val primaryChannel: SegmentChannel,
    val allChannels: List<SegmentChannel>,
    val score: Float,
    val speakerCount: Int,
    val hookLine: String,
    val title: String,
    val fingerprint: String,
    val sourceCues: List<Cue>
) {
    fun toClipSegment(): ClipSegment = ClipSegment(
        startMs = startMs,
        endMs = endMs,
        reason = title,
        tag = primaryChannel.label
    )
}

private val lexicon = mapOf(
    SegmentChannel.SWEET to listOf(
        "喜欢你", "想你", "抱一下", "贴贴", "牵手", "宝贝", "老婆", "可爱", "心动",
        "脸红", "害羞", "甜", "庚依", "小十一", "喂水", "靠一下", "过来", "抱", "乖"
    ),
    SegmentChannel.FUNNY to listOf(
        "哈哈", "笑死", "笑不活", "离谱", "救命", "别闹", "绷不住", "笑喷", "无语",
        "你猜", "拍桌", "喷水", "翻车", "我服了"
    ),
    SegmentChannel.STORY to listOf(
        "然后呢", "结果", "后来", "当时", "因为", "所以", "其实", "没想到", "第二天",
        "那天晚上", "之前", "有一次"
    ),
    SegmentChannel.TALENT to listOf(
        "唱歌", "清唱", "开麦", "伴奏", "副歌", "来一段", "跳一个", "跳舞", "表演",
        "唱一首", "升调", "降调", "再来一个"
    ),
    SegmentChannel.WHITE_BLACK to listOf(
        "装的", "骗你的", "其实", "反转", "你还真信", "没想到吧", "演的", "我故意的",
        "逗你的", "白切黑"
    )
)

private val weights = mapOf(
    SegmentChannel.TALENT to 1.6f,
    SegmentChannel.WHITE_BLACK to 1.5f,
    SegmentChannel.SWEET to 1.4f,
    SegmentChannel.FUNNY to 1.2f,
    SegmentChannel.STORY to 1.0f
)
private val punctuation = Regex("""[\s，。、！？!?,.:：;；"＂'‘’《》【】（）()~…—\-]""")

private data class ScoredWindow(
    val startMs: Long,
    val endMs: Long,
    val cues: List<Cue>,
    val normalizedText: String,
    val speakers: Set<String>,
    val scores: Map<SegmentChannel, Int>,
    val score: Float
)

private fun normalize(text: String): String = punctuation.replace(text, "").lowercase()

private fun fingerprint(text: String): String {
    var hash = 0x811c9dc5.toInt()
    for (char in text) {
        hash = hash xor char.code
        hash *= 0x01000193
    }
    return hash.toUInt().toString(16)
}

private fun countOccurrences(text: String, keyword: String): Int {
    var count = 0
    var from = 0
    while (true) {
        val index = text.indexOf(keyword, from)
        if (index < 0) return count
        count++
        from = index + keyword.length
    }
}

private fun buildScoredWindows(
    cues: List<Cue>,
    maxGapMs: Long,
    maxDurationMs: Long,
    minDurationMs: Long
): List<ScoredWindow> {
    if (cues.isEmpty()) return emptyList()

    val grouped = mutableListOf<List<Cue>>()
    var current = mutableListOf(cues.minBy { it.startMs })
    for (cue in cues.sortedBy { it.startMs }.drop(1)) {
        val gap = cue.startMs - current.last().endMs
        val duration = cue.endMs - current.first().startMs
        if (gap <= maxGapMs && duration <= maxDurationMs) {
            current.add(cue)
        } else {
            grouped.add(current)
            current = mutableListOf(cue)
        }
    }
    grouped.add(current)

    return grouped.mapNotNull { window ->
        val start = window.first().startMs
        val end = window.last().endMs
        if (end - start < minDurationMs) return@mapNotNull null

        val text = normalize(window.joinToString("") { it.text })
        val speakers = window.mapNotNull { it.speakerLabel?.takeIf(String::isNotBlank) }.toSet()
        val scores = SegmentChannel.entries.associateWith { channel ->
            lexicon.getValue(channel).sumOf { countOccurrences(text, it) }
        }.toMutableMap()
        scores[SegmentChannel.FUNNY] = scores.getValue(SegmentChannel.FUNNY).let {
            if (it >= 3) it + 2 else it
        }
        scores[SegmentChannel.TALENT] = scores.getValue(SegmentChannel.TALENT).let {
            if (it > 0) kotlin.math.ceil(it * 1.6).toInt() else 0
        }
        val totalScore = scores.entries.sumOf { (channel, count) ->
            count * weights.getValue(channel).toDouble()
        }.toFloat()
        ScoredWindow(start, end, window, text, speakers, scores, totalScore)
    }
}

private fun similarText(first: String, second: String, threshold: Float = 0.45f): Boolean {
    if (first.length < 3 || second.length < 3) return first == second
    val firstGrams = first.windowed(3).toSet()
    val secondGrams = second.windowed(3).toSet()
    if (firstGrams.isEmpty() || secondGrams.isEmpty()) return false
    val overlap = firstGrams.count { it in secondGrams }.toFloat() /
        min(firstGrams.size, secondGrams.size)
    return overlap >= threshold
}

private fun titleFor(window: ScoredWindow): String {
    val channel = window.scores.entries.maxByOrNull { it.value }?.key ?: SegmentChannel.STORY
    val prefix = when (channel) {
        SegmentChannel.SWEET -> "甜到"
        SegmentChannel.FUNNY -> "笑不活"
        SegmentChannel.STORY -> "原来"
        SegmentChannel.TALENT -> "这一段"
        SegmentChannel.WHITE_BLACK -> "反转"
    }
    val hook = window.cues.maxByOrNull { it.text.length }?.text.orEmpty()
    return "【東黄剪辑】$prefix${hook}".take(30)
}

fun pickSegments(
    cues: List<Cue>,
    targetCount: Int = 3,
    talentQuota: Int = 1,
    requireBothSpeakers: Boolean = true,
    paddingMs: Long = 900,
    minGapMs: Long = 20_000
): List<PickedSegment> {
    if (targetCount <= 0) return emptyList()
    val candidates = buildScoredWindows(
        cues = cues.sortedBy { it.startMs },
        maxGapMs = 2_200,
        maxDurationMs = 85_000,
        minDurationMs = 6_000
    ).asSequence()
        .filter { it.score > 0f }
        .filter {
            !requireBothSpeakers ||
                it.speakers.size >= 2 ||
                it.scores.getValue(SegmentChannel.TALENT) > 0
        }
        .sortedByDescending { it.score }
        .toList()

    val selected = mutableListOf<ScoredWindow>()
    val fingerprints = mutableSetOf<String>()

    fun canAdd(candidate: ScoredWindow): Boolean {
        val candidateFingerprint = fingerprint(candidate.normalizedText.take(60))
        if (candidateFingerprint in fingerprints) return false
        return selected.none { existing ->
            val tooClose = candidate.startMs < existing.endMs + minGapMs &&
                existing.startMs < candidate.endMs + minGapMs
            tooClose || similarText(candidate.normalizedText, existing.normalizedText)
        }
    }

    fun add(candidate: ScoredWindow) {
        selected.add(candidate)
        fingerprints.add(fingerprint(candidate.normalizedText.take(60)))
    }

    for (candidate in candidates) {
        if (selected.count { it.scores.getValue(SegmentChannel.TALENT) > 0 } >= talentQuota) break
        if (candidate.scores.getValue(SegmentChannel.TALENT) > 0 && canAdd(candidate)) add(candidate)
    }

    if (selected.size < targetCount) {
        candidates.firstOrNull {
            it.scores.getValue(SegmentChannel.WHITE_BLACK) > 0 && canAdd(it)
        }?.let(::add)
    }

    for (candidate in candidates) {
        if (selected.size >= targetCount) break
        if (canAdd(candidate)) add(candidate)
    }

    return selected.sortedBy { it.startMs }.map { window ->
        val primary = window.scores.entries.maxByOrNull { it.value }?.key ?: SegmentChannel.STORY
        val start = max(0L, window.startMs - paddingMs)
        val end = window.endMs + paddingMs
        PickedSegment(
            startMs = start,
            endMs = end,
            durationMs = end - start,
            primaryChannel = primary,
            allChannels = window.scores.filterValues { it > 0 }.keys.toList(),
            score = round(window.score * 10f) / 10f,
            speakerCount = window.speakers.size,
            hookLine = window.cues.firstOrNull()?.text?.take(24).orEmpty(),
            title = titleFor(window),
            fingerprint = fingerprint(window.normalizedText.take(60)),
            sourceCues = window.cues
        )
    }
}

fun buildSrtForSegment(segment: PickedSegment): String {
    fun formatTime(milliseconds: Long): String {
        val hours = (milliseconds / 3_600_000).toString().padStart(2, '0')
        val minutes = ((milliseconds % 3_600_000) / 60_000).toString().padStart(2, '0')
        val seconds = ((milliseconds % 60_000) / 1_000).toString().padStart(2, '0')
        val millis = (milliseconds % 1_000).toString().padStart(3, '0')
        return "$hours:$minutes:$seconds,$millis"
    }

    return segment.sourceCues
        .filter { it.endMs > segment.startMs && it.startMs < segment.endMs }
        .mapIndexed { index, cue ->
            val start = max(0L, cue.startMs - segment.startMs)
            val end = max(start + 200, min(segment.endMs - segment.startMs, cue.endMs - segment.startMs))
            "${index + 1}\n${formatTime(start)} --> ${formatTime(end)}\n${cue.text}\n"
        }
        .joinToString("\n")
}

val SegmentChannel.label: String
    get() = when (this) {
        SegmentChannel.SWEET -> "甜蜜"
        SegmentChannel.FUNNY -> "搞笑"
        SegmentChannel.STORY -> "故事"
        SegmentChannel.TALENT -> "才艺"
        SegmentChannel.WHITE_BLACK -> "白切黑"
    }
