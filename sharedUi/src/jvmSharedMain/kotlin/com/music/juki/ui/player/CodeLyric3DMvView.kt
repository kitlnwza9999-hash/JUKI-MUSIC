package com.music.juki.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlin.math.sin

// One Dark / Tokyo Night pastel syntax palette (from Code Lyric 3D MV V2)
private val IdeBg = Color(0xFF0A0D16)
private val IdeHeaderBg = Color(0xFF101524)
private val IdeBorder = Color(0x2E94A3B8)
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
 * Formats a lyric line into poetic One Dark TypeScript syntax tokens.
 */
private fun tokenizeLyricAsCode(index: Int, rawText: String): List<CodeToken> {
    val clean = rawText.trim()
    if (clean.isEmpty()) {
        return listOf(CodeToken("// ♪ ...", TokenComment, italic = true))
    }
    return when (index % 5) {
        0 -> listOf(
            CodeToken("const ", TokenKeyword, bold = true),
            CodeToken("vibe", TokenVar),
            CodeToken(" = ", TokenPunct),
            CodeToken("\"$clean\"", TokenStr, bold = true),
            CodeToken(";", TokenPunct),
        )
        1 -> listOf(
            CodeToken("await ", TokenKeyword, bold = true),
            CodeToken("heart", TokenObj),
            CodeToken(".", TokenPunct),
            CodeToken("sing", TokenFn),
            CodeToken("(", TokenPunct),
            CodeToken("\"$clean\"", TokenStrGold, bold = true),
            CodeToken(");", TokenPunct),
        )
        2 -> listOf(
            CodeToken("emit", TokenFn, bold = true),
            CodeToken("(", TokenPunct),
            CodeToken("\"$clean\"", TokenStr, bold = true),
            CodeToken(");", TokenPunct),
        )
        3 -> listOf(
            CodeToken("// $clean", TokenComment, italic = true, bold = true),
        )
        else -> listOf(
            CodeToken("return ", TokenKeyword, bold = true),
            CodeToken("feel", TokenFn),
            CodeToken("(", TokenPunct),
            CodeToken("\"$clean\"", TokenStrGold, bold = true),
            CodeToken(");", TokenPunct),
        )
    }
}

private fun buildTypedAnnotatedCode(
    tokens: List<CodeToken>,
    progress: Float,
    showCaret: Boolean,
    caretAlpha: Float,
    dimFactor: Float,
): AnnotatedString {
    val allClusters = ArrayList<Pair<String, CodeToken>>()
    for (tok in tokens) {
        for (cl in splitThaiSafeGraphemes(tok.text)) {
            allClusters.add(cl to tok)
        }
    }
    val total = allClusters.size.coerceAtLeast(1)
    val visibleCount = (total * progress.coerceIn(0f, 1f)).toInt().coerceIn(0, allClusters.size)

    return buildAnnotatedString {
        for (i in 0 until visibleCount) {
            val (cl, tok) = allClusters[i]
            val glowShadow = if (dimFactor >= 0.9f) {
                Shadow(
                    color = tok.color.copy(alpha = 0.55f),
                    offset = Offset.Zero,
                    blurRadius = 12f,
                )
            } else {
                null
            }
            pushStyle(
                SpanStyle(
                    color = tok.color.copy(alpha = dimFactor),
                    fontWeight = if (tok.bold) FontWeight.SemiBold else FontWeight.Normal,
                    fontStyle = if (tok.italic) FontStyle.Italic else FontStyle.Normal,
                    shadow = glowShadow,
                )
            )
            append(cl)
            pop()
        }
        if (showCaret) {
            pushStyle(
                SpanStyle(
                    color = JukiPurple.copy(alpha = caretAlpha),
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(
                        color = JukiPurple.copy(alpha = caretAlpha * 0.9f),
                        offset = Offset.Zero,
                        blurRadius = 14f,
                    ),
                )
            )
            append("▍")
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
 * Live 60fps Jetpack Compose "Code Lyric 3D MV" view:
 * Transforms synced lyrics into a 3D-tilted One Dark OLED IDE with real-time
 * Thai-safe typing animation, syntax bloom, blinking caret, and rising spark dust.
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

    val activeIndex by remember(nonEmptyLines, isSynced) {
        derivedStateOf {
            if (!isSynced || nonEmptyLines.isEmpty()) 0
            else {
                val now = clock.longValue
                var idx = 0
                for (i in nonEmptyLines.indices) {
                    if (nonEmptyLines[i].timeMs <= now + 80L) idx = i else break
                }
                idx
            }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex, trackKey) {
        if (nonEmptyLines.isNotEmpty()) {
            val target = (activeIndex - 2).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    // Silky-smooth 3D perspective camera sway + caret blink + spark drift
    val infinite = rememberInfiniteTransition(label = "code3dMvMotion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cameraPhase",
    )
    val caretPulse by infinite.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "caretBlink",
    )

    var zoomEnabled by remember { mutableStateOf(false) }

    val cameraScale by animateFloatAsState(
        targetValue = if (zoomEnabled) 1.22f else 1.0f,
        animationSpec = tween(420),
        label = "cameraScale",
    )
    val rotX by animateFloatAsState(
        targetValue = if (isPlaying) (if (zoomEnabled) 10.5f else 6.5f) + sin(phase) * 2.4f else 2.5f,
        animationSpec = tween(600),
        label = "rotX",
    )
    val rotY by animateFloatAsState(
        targetValue = if (isPlaying) cos(phase * 0.7f) * (if (zoomEnabled) 7.5f else 5.2f) else 0f,
        animationSpec = tween(600),
        label = "rotY",
    )
    val rotZ by animateFloatAsState(
        targetValue = if (isPlaying) sin(phase * 0.5f) * (if (zoomEnabled) 1.8f else 1.1f) else 0f,
        animationSpec = tween(600),
        label = "rotZ",
    )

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
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapBackground,
            )
            .padding(horizontal = 10.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Floating luminous micro-spark dust behind/around the 3D IDE card
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Soft ambient JUKI blue/purple phosphor glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(JukiBlue.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(w * 0.22f, h * 0.28f),
                    radius = w * 0.65f,
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.22f, h * 0.28f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(JukiPurple.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(w * 0.80f, h * 0.68f),
                    radius = w * 0.60f,
                ),
                radius = w * 0.60f,
                center = Offset(w * 0.80f, h * 0.68f),
            )
            // Rising micro-sparks
            val sparkColors = listOf(Color.White, TokenFn, TokenKeyword, TokenStrGold, JukiPurple)
            for (i in 0 until 18) {
                val seed = i * 1.6180339f
                val t = ((phase / (2f * PI.toFloat())) + (seed % 1f)) % 1f
                val x = w * (0.08f + ((i * 37) % 84) / 100f) + sin(phase + seed) * 14f
                val y = h * (1f - t)
                val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * if (isPlaying) 0.72f else 0.25f
                val r = 1.6f + (i % 3) * 1.1f
                drawCircle(
                    color = sparkColors[i % sparkColors.size].copy(alpha = alpha),
                    radius = r,
                    center = Offset(x, y),
                )
            }
        }

        // 3D-tilted One Dark OLED IDE Window
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = cameraScale
                    scaleY = cameraScale
                    rotationX = rotX
                    rotationY = rotY
                    rotationZ = rotZ
                    cameraDistance = 14f * density
                }
                .clip(RoundedCornerShape(20.dp))
                .background(IdeBg.copy(alpha = 0.90f))
                .border(1.dp, IdeBorder, RoundedCornerShape(20.dp)),
        ) {
            // IDE Titlebar with macOS traffic lights + filename tab + interactive Zoom effect button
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
                        text = if (zoomEnabled) "ZOOM ON" else "ZOOM",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                    )
                }
            }

            // Code Editor Body
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 18.dp, bottom = 72.dp, start = 10.dp, end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                itemsIndexed(tokenizedLines, key = { idx, pair -> "${trackKey}_${idx}_${pair.first.timeMs}" }) { index, (line, tokens) ->
                    val isCurrent = index == activeIndex
                    val isPast = index < activeIndex
                    val now = clock.longValue

                    // Compute smooth typing progress [0..1] for the active line
                    val progress = when {
                        !isSynced -> 1f
                        isPast -> 1f
                        isCurrent -> {
                            val startMs = line.timeMs
                            val nextStart = nonEmptyLines.getOrNull(index + 1)?.timeMs
                            val endMs = line.sungUntilMs
                                ?: nextStart
                                ?: (startMs + 3200L)
                            val span = (endMs - startMs).coerceIn(600L, 6500L)
                            val typingWindow = (span * 0.78f).coerceAtLeast(450f)
                            ((now - startMs) / typingWindow).coerceIn(0.08f, 1f)
                        }
                        else -> 1f // Future ghost lines shown dimmed
                    }

                    val dimFactor = when {
                        isCurrent -> 1f
                        isPast -> 0.56f
                        else -> 0.22f
                    }

                    val annotated = buildTypedAnnotatedCode(
                        tokens = tokens,
                        progress = progress,
                        showCaret = isCurrent && isSynced,
                        caretAlpha = caretPulse,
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
                                            JukiBlue.copy(alpha = 0.20f),
                                            JukiPurple.copy(alpha = 0.12f),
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
                    text = "Ln ${activeIndex + 1}/${nonEmptyLines.size.coerceAtLeast(1)}  ·  UTF-8",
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
