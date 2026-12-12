package com.music.juki.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.juki.data.lyrics.LyricLine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

// One Dark / Tokyo Night pastel syntax palette (Code Lyric 3D MV V2)
private val IdeBg = Color(0xFF090C14)
private val IdeHeaderBg = Color(0xFF101524)
private val IdeBorder = Color(0x3394A3B8)
private val TokenKeyword = Color(0xFFC678DD)   // Soft orchid purple
private val TokenFn = Color(0xFF61AFEF)        // Sky cyan-blue
private val TokenObj = Color(0xFFE06C75)       // Warm coral-rose
private val TokenVar = Color(0xFFE5C07B)       // Warm honey amber
private val TokenStr = Color(0xFF98C379)       // Soft sage-mint green
private val TokenStrGold = Color(0xFFE5C07B)   // Glowing honey string
private val TokenComment = Color(0xFFE879A9)   // Emotional italic rose-magenta
private val TokenPunct = Color(0xFF94A3B8)     // Cool muted slate
private val JukiBlue = Color(0xFF1758AF)
private val JukiPurple = Color(0xFFD43BFF)

private data class CodeToken(
    val text: String,
    val color: Color,
    val italic: Boolean = false,
    val bold: Boolean = false,
    val isLyricBody: Boolean = false,
)

/**
 * Splits text into Thai-safe grapheme clusters so combining vowels, tone marks,
 * and sara am (0x0E33) stay attached to their base consonant while typing.
 */
private fun splitThaiSafeGraphemes(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val clusters = ArrayList<String>(text.length)
    for (ch in text) {
        val code = ch.code
        val isCombining =
            (code in 0x0E31..0x0E3A && code != 0x0E32) ||
                (code in 0x0E47..0x0E4E)
        if (isCombining && clusters.isNotEmpty()) {
            clusters[clusters.lastIndex] = clusters[clusters.lastIndex] + ch
        } else {
            clusters.add(ch.toString())
        }
    }
    return clusters
}

/**
 * Formats a lyric line into poetic One Dark TypeScript syntax tokens, marking the
 * lyric body token so its typing progress follows exact word/syllable audio timing.
 */
private fun tokenizeLyricAsCode(index: Int, rawText: String): List<CodeToken> {
    val clean = rawText.trim()
    if (clean.isEmpty()) {
        return listOf(CodeToken("// ♪ ...", TokenComment, italic = true, isLyricBody = true))
    }
    return when (index % 5) {
        0 -> listOf(
            CodeToken("const ", TokenKeyword, bold = true),
            CodeToken("vibe", TokenVar),
            CodeToken(" = \"", TokenPunct),
            CodeToken(clean, TokenStr, bold = true, isLyricBody = true),
            CodeToken("\";", TokenPunct),
        )
        1 -> listOf(
            CodeToken("await ", TokenKeyword, bold = true),
            CodeToken("heart", TokenObj),
            CodeToken(".", TokenPunct),
            CodeToken("sing", TokenFn),
            CodeToken("(\"", TokenPunct),
            CodeToken(clean, TokenStrGold, bold = true, isLyricBody = true),
            CodeToken("\");", TokenPunct),
        )
        2 -> listOf(
            CodeToken("emit", TokenFn, bold = true),
            CodeToken("(\"", TokenPunct),
            CodeToken(clean, TokenStr, bold = true, isLyricBody = true),
            CodeToken("\");", TokenPunct),
        )
        3 -> listOf(
            CodeToken("// ", TokenComment, italic = true),
            CodeToken(clean, TokenComment, italic = true, bold = true, isLyricBody = true),
        )
        else -> listOf(
            CodeToken("return ", TokenKeyword, bold = true),
            CodeToken("feel", TokenFn),
            CodeToken("(\"", TokenPunct),
            CodeToken(clean, TokenStrGold, bold = true, isLyricBody = true),
            CodeToken("\");", TokenPunct),
        )
    }
}

/**
 * Computes exact [0..1] sung progress for a [LyricLine] at [nowMs].
 * Uses true word/syllable timing ([LyricLine.words]) whenever available,
 * and falls back to [LyricLine.timeMs]..[endMs] for line-synced lyrics.
 */
private fun lyricProgressAt(
    line: LyricLine,
    nextLineTimeMs: Long?,
    nowMs: Long,
): Float {
    if (nowMs < line.timeMs) return 0f
    if (line.words.isNotEmpty()) {
        var totalChars = 0f
        var sungChars = 0f
        for (w in line.words) {
            val len = w.text.length.coerceAtLeast(1).toFloat()
            totalChars += len
            sungChars += w.charsSungAt(nowMs).coerceIn(0f, len)
        }
        return if (totalChars > 0f) (sungChars / totalChars).coerceIn(0f, 1f) else 1f
    }
    val endMs = line.sungUntilMs
        ?: nextLineTimeMs
        ?: (line.timeMs + 3200L)
    val span = (endMs - line.timeMs).coerceAtLeast(350L)
    return ((nowMs - line.timeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
}

/**
 * Builds the typed code line where:
 * - Code prefix appears immediately when the line starts (`nowMs >= line.timeMs`)
 * - Lyric body types out character-by-character in exact sync with audio ([lyricProgress])
 * - Closing punctuation snaps in as the line finishes (dimmed auto-close ahead of caret, V2 style)
 */
private fun buildV2TypedCode(
    tokens: List<CodeToken>,
    lyricProgress: Float,
    isActive: Boolean,
    caretAlpha: Float,
    dimFactor: Float,
): AnnotatedString {
    val bodyIdx = tokens.indexOfFirst { it.isLyricBody }.coerceAtLeast(0)
    return buildAnnotatedString {
        // 1. Prefix tokens (before lyric body) — typed instantly as line ignites
        for (ti in 0 until bodyIdx) {
            val tok = tokens[ti]
            pushStyle(
                SpanStyle(
                    color = tok.color.copy(alpha = dimFactor),
                    fontWeight = if (tok.bold) FontWeight.SemiBold else FontWeight.Normal,
                    fontStyle = if (tok.italic) FontStyle.Italic else FontStyle.Normal,
                    shadow = if (isActive) Shadow(tok.color.copy(alpha = 0.55f), Offset.Zero, 12f) else null,
                )
            )
            append(tok.text)
            pop()
        }

        // 2. Lyric body token — typed Thai-safely in exact sync with vocal progress
        val bodyTok = tokens[bodyIdx]
        val clusters = splitThaiSafeGraphemes(bodyTok.text)
        val visCount = if (!isActive) {
            clusters.size
        } else {
            (clusters.size * lyricProgress.coerceIn(0f, 1f)).toInt().coerceIn(0, clusters.size)
        }
        for (ci in 0 until visCount) {
            val isFresh = isActive && ci >= (visCount - 2).coerceAtLeast(0)
            val charColor = if (isFresh) Color.White else bodyTok.color
            pushStyle(
                SpanStyle(
                    color = charColor.copy(alpha = dimFactor),
                    fontWeight = if (bodyTok.bold || isFresh) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (bodyTok.italic) FontStyle.Italic else FontStyle.Normal,
                    shadow = Shadow(
                        color = bodyTok.color.copy(alpha = if (isActive) 0.72f else 0.35f),
                        offset = Offset.Zero,
                        blurRadius = if (isFresh) 16f else 10f,
                    ),
                )
            )
            append(clusters[ci])
            pop()
        }

        // 3. Glowing Caret right at the active typing tip
        if (isActive) {
            val caretColor = bodyTok.color
            pushStyle(
                SpanStyle(
                    color = caretColor.copy(alpha = caretAlpha),
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(
                        color = caretColor.copy(alpha = caretAlpha * 0.95f),
                        offset = Offset.Zero,
                        blurRadius = 16f,
                    ),
                )
            )
            append("▍")
            pop()
        }

        // 4. Suffix tokens (auto-closing quote/semicolon dimmed ahead of caret, lit once finished)
        val finished = !isActive || lyricProgress >= 0.98f
        for (ti in (bodyIdx + 1) until tokens.size) {
            val tok = tokens[ti]
            val suffixAlpha = if (finished) dimFactor else dimFactor * 0.28f
            pushStyle(
                SpanStyle(
                    color = tok.color.copy(alpha = suffixAlpha),
                    fontWeight = if (tok.bold) FontWeight.SemiBold else FontWeight.Normal,
                )
            )
            append(tok.text)
            pop()
        }
    }
}

/**
 * Circular toggle button matching [TranslationToggleButton] & [RomanizationToggleButton],
 * enabling the live "Code Lyric 3D MV" OLED IDE experience inside the lyrics panel.
 */
@Composable
internal fun CodeLyricMvToggleButton(
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalPlayerChrome.current
    val discAlpha by animateFloatAsState(
        targetValue = if (active) 0.92f else 0.18f,
        label = "codeMvDisc",
    )
    val tint = when {
        !enabled -> chromeWhite(0.42f)
        active -> Color.White
        else -> chromeWhite(0.82f)
    }

    Box(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .additiveChrome(chrome && !active)
            .background(
                brush = if (active) {
                    Brush.linearGradient(listOf(JukiBlue, JukiPurple))
                } else {
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = discAlpha),
                            Color.White.copy(alpha = discAlpha),
                        )
                    )
                },
            )
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) Color.White.copy(alpha = 0.35f) else Color.Transparent,
                shape = CircleShape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = "Code 3D MV",
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "3D MV",
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

/**
 * Live 60fps Jetpack Compose "Code Lyric 3D MV V2" view:
 * - True line-by-line appearance synced to [LyricPlayhead] (future lines stay hidden until sung)
 * - Exact word/syllable-synced character typing ([LyricWord.charsSungAt]) with Thai grapheme safety
 * - Authentic V2 Gimbal-Banking 3D camera + Macro Zoom (`rotX 14..19°`, `rotY -17..+16°`, `rotZ -7.5..+7.5°`)
 *   with smooth exponential dt-invariant inertia and interactive ZOOM toggle!
 */
@Composable
internal fun CodeLyric3DMvView(
    lines: List<LyricLine>,
    songTitle: String,
    trackKey: String,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    active: Boolean = true,
    onSeekToLine: (Long) -> Unit,
    onTapBackground: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val clock = rememberLyricClock(trackKey, playhead, isPlaying, active)
    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    val nonEmptyLines = remember(lines) { lines.filter { !it.isGap } }
    val tokenizedLines = remember(nonEmptyLines) {
        nonEmptyLines.mapIndexed { idx, line -> line to tokenizeLyricAsCode(idx, line.text) }
    }

    // Active line index: -1 before the first lyric starts (waiting intro!)
    val activeIndex by remember(nonEmptyLines, isSynced) {
        derivedStateOf {
            if (!isSynced) {
                if (nonEmptyLines.isEmpty()) -1 else 0
            } else {
                val now = clock.longValue
                var idx = -1
                for (i in nonEmptyLines.indices) {
                    if (now >= nonEmptyLines[i].timeMs) idx = i else break
                }
                idx
            }
        }
    }

    // Line-by-line reveal: only show lines that have already started singing!
    val visibleLines by remember(tokenizedLines, activeIndex, isSynced) {
        derivedStateOf {
            if (!isSynced) tokenizedLines
            else if (activeIndex < 0) emptyList()
            else tokenizedLines.take(activeIndex + 1)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex, trackKey) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    // Interactive V2 Macro Zoom toggle (defaults ON for authentic V2 experience!)
    var zoomEnabled by remember { mutableStateOf(true) }

    // Silky dt-invariant V2 Gimbal-Banking Camera State (ported from cameraMathV2.ts)
    var camRotX by remember { mutableFloatStateOf(15.0f) }
    var camRotY by remember { mutableFloatStateOf(-10.0f) }
    var camRotZ by remember { mutableFloatStateOf(-4.5f) }
    var camZoom by remember { mutableFloatStateOf(1.28f) }
    var camShiftX by remember { mutableFloatStateOf(0f) }
    var camShiftY by remember { mutableFloatStateOf(0f) }
    var animSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active, zoomEnabled, isPlaying, nonEmptyLines) {
        if (!active) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                if (isPlaying) animSec += dt

                val nowMs = clock.longValue
                val idx = activeIndex
                val curLine = nonEmptyLines.getOrNull(idx)
                val nextLineMs = nonEmptyLines.getOrNull(idx + 1)?.timeMs
                val prog = if (curLine != null && isSynced) {
                    lyricProgressAt(curLine, nextLineMs, nowMs)
                } else 0.5f

                // Detect interlude / post-line breathing pullback
                val isPullback = curLine == null || (isSynced && curLine.sungUntilMs != null && nowMs > curLine.sungUntilMs!! + 450L)
                val bankDir = if (idx % 2 == 0) -1f else 1f
                val swayA = sin(animSec * 0.65f)
                val swayB = cos(animSec * 0.48f)

                val targetRotX: Float
                val targetRotY: Float
                val targetRotZ: Float
                val targetZoom: Float
                val targetShiftX: Float
                val targetShiftY: Float

                if (!isPlaying) {
                    targetRotX = 4.0f
                    targetRotY = 0f
                    targetRotZ = 0f
                    targetZoom = 1.0f
                    targetShiftX = 0f
                    targetShiftY = 0f
                } else if (zoomEnabled && !isPullback) {
                    // Authentic V2 close-up Gimbal Banking + macro zoom tracking typed text
                    targetRotX = 15.5f + swayB * 3.0f
                    targetRotY = (bankDir * 8.2f + (prog - 0.45f) * 11.5f + swayA * 3.6f).coerceIn(-16.5f, 16.5f)
                    targetRotZ = (bankDir * 4.6f + (prog - 0.40f) * 5.0f * -bankDir + swayA * 1.4f).coerceIn(-7.5f, 7.5f)
                    targetZoom = 1.32f + sin(animSec * 1.8f) * 0.025f
                    targetShiftX = (0.38f - prog) * 72f
                    targetShiftY = -18f + swayB * 6f
                } else if (zoomEnabled && isPullback) {
                    // Breathing Pull-Back Reveal between stanzas / intro
                    targetRotX = 7.5f + swayB * 1.4f
                    targetRotY = -7.5f + swayA * 2.0f
                    targetRotZ = -3.2f
                    targetZoom = 0.96f
                    targetShiftX = 0f
                    targetShiftY = 0f
                } else {
                    // Calm 3D overview mode when user toggles ZOOM OFF
                    targetRotX = 6.0f + swayB * 2.0f
                    targetRotY = swayA * 4.5f
                    targetRotZ = sin(animSec * 0.45f) * 1.0f
                    targetZoom = 1.0f
                    targetShiftX = 0f
                    targetShiftY = 0f
                }

                // Silky dt-invariant exponential glide rates (from cameraMathV2.ts)
                val alphaRot = 1f - exp(-dt * 2.6f)
                val alphaZoom = 1f - exp(-dt * 3.8f)
                val alphaPos = 1f - exp(-dt * 5.2f)

                camRotX += (targetRotX - camRotX) * alphaRot
                camRotY += (targetRotY - camRotY) * alphaRot
                camRotZ += (targetRotZ - camRotZ) * alphaRot
                camZoom += (targetZoom - camZoom) * alphaZoom
                camShiftX += (targetShiftX - camShiftX) * alphaPos
                camShiftY += (targetShiftY - camShiftY) * alphaPos
            }
        }
    }

    val caretAlpha = (0.25f + 0.75f * ((sin(animSec * 9.5f) + 1f) * 0.5f))

    val safeFileName = remember(songTitle) {
        val cleaned = songTitle.trim()
            .replace(Regex("[^a-zA-Z0-9ก-๛ _-]"), "")
            .replace(Regex("\\s+"), "_")
            .take(22)
        if (cleaned.isEmpty()) "juki_lyrics.ts" else "$cleaned.ts"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapBackground,
            )
            // Leave clear breathing room above the floating bottom lyrics buttons (34dp + gap)
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 46.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Floating luminous micro-spark dust behind/around the 3D IDE card
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(JukiBlue.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(w * 0.20f, h * 0.25f),
                    radius = w * 0.65f,
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.20f, h * 0.25f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(JukiPurple.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(w * 0.80f, h * 0.70f),
                    radius = w * 0.60f,
                ),
                radius = w * 0.60f,
                center = Offset(w * 0.80f, h * 0.70f),
            )
            val sparkColors = listOf(Color.White, TokenFn, TokenKeyword, TokenStrGold, JukiPurple)
            val sparkCount = if (zoomEnabled) 24 else 14
            for (i in 0 until sparkCount) {
                val seed = i * 1.6180339f
                val t = ((animSec * 0.18f) + (seed % 1f)) % 1f
                val x = w * (0.06f + ((i * 37) % 88) / 100f) + sin(animSec * 1.4f + seed) * 14f
                val y = h * (1f - t)
                val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * if (isPlaying) 0.78f else 0.25f
                val r = 1.6f + (i % 3) * 1.1f
                drawCircle(
                    color = sparkColors[i % sparkColors.size].copy(alpha = alpha),
                    radius = r,
                    center = Offset(x, y),
                )
            }
        }

        // Stationary One Dark OLED IDE Frame — keeps titlebar, ZOOM button & statusbar
        // cleanly inside bounds so nothing ever overlaps player controls!
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp))
                .background(IdeBg.copy(alpha = 0.92f))
                .border(1.dp, IdeBorder, RoundedCornerShape(20.dp)),
        ) {
            // IDE Titlebar with macOS traffic lights + filename tab + Zoom toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IdeHeaderBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFF5F56)))
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFFBD2E)))
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF27C93F)))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = safeFileName,
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (zoomEnabled) {
                                Brush.linearGradient(listOf(JukiBlue, JukiPurple))
                            } else {
                                Brush.linearGradient(listOf(Color(0x3394A3B8), Color(0x3394A3B8)))
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { zoomEnabled = !zoomEnabled },
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (zoomEnabled) "ZOOM ON" else "ZOOM OFF",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                    )
                }
            }

            // Clipped 3D Gimbal-Banking + Macro Zoom Code Viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
            // Code Editor Body — lines appear one-by-one strictly synced to audio!
            if (visibleLines.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = camShiftX
                            translationY = camShiftY
                            scaleX = camZoom
                            scaleY = camZoom
                            rotationX = camRotX
                            rotationY = camRotY
                            rotationZ = camRotZ
                            cameraDistance = 12f * density
                        }
                        .padding(20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "01  ",
                            color = Color(0xFF475569),
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = "// waiting for vocals...",
                            color = TokenComment.copy(alpha = 0.78f),
                            fontSize = 15.sp,
                            fontFamily = FontFamily.Monospace,
                            fontStyle = FontStyle.Italic,
                        )
                        Text(
                            text = " ▍",
                            color = JukiPurple.copy(alpha = caretAlpha),
                            fontSize = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 24.dp, bottom = 120.dp, start = 14.dp, end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = camShiftX
                            translationY = camShiftY
                            scaleX = camZoom
                            scaleY = camZoom
                            rotationX = camRotX
                            rotationY = camRotY
                            rotationZ = camRotZ
                            cameraDistance = 12f * density
                        },
                ) {
                    itemsIndexed(
                        visibleLines,
                        key = { idx, pair -> "${trackKey}_${idx}_${pair.first.timeMs}" },
                    ) { index, (line, tokens) ->
                        val isCurrent = index == activeIndex
                        val nowMs = clock.longValue
                        val nextStart = nonEmptyLines.getOrNull(index + 1)?.timeMs
                        val prog = if (!isSynced) 1f else lyricProgressAt(line, nextStart, nowMs)

                        val dimFactor = when {
                            isCurrent -> 1f
                            zoomEnabled -> 0.42f
                            else -> 0.62f
                        }

                        val annotated = buildV2TypedCode(
                            tokens = tokens,
                            lyricProgress = prog,
                            isActive = isCurrent && isSynced,
                            caretAlpha = caretAlpha,
                            dimFactor = dimFactor,
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isCurrent) {
                                        Brush.horizontalGradient(
                                            listOf(
                                                JukiBlue.copy(alpha = 0.24f),
                                                JukiPurple.copy(alpha = 0.14f),
                                                Color.Transparent,
                                            )
                                        )
                                    } else {
                                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                    }
                                )
                                .clickable {
                                    if (isSynced) onSeekToLine(line.timeMs)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = (index + 1).toString().padStart(2, '0'),
                                color = if (isCurrent) TokenKeyword else Color(0xFF475569),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .width(28.dp)
                                    .padding(top = 3.dp),
                            )
                            Text(
                                text = annotated,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = if (isCurrent) 16.sp else 14.sp,
                                    lineHeight = if (isCurrent) 24.sp else 21.sp,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            }

            // IDE Footer Status Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IdeHeaderBg)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Ln ${(activeIndex + 1).coerceAtLeast(1)}/${nonEmptyLines.size.coerceAtLeast(1)}  ·  UTF-8",
                    color = Color(0xFF64748B),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = "TypeScript  ·  KITLNWZA",
                    color = TokenKeyword.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
