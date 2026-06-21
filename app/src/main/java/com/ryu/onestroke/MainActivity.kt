package com.ryu.onestroke

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ryu.onestroke.ui.AppTheme
import com.ryu.onestroke.ui.Brand
import kotlin.math.abs
import kotlin.math.hypot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) { GameScreen() }
            }
        }
    }
}

/** 난이도 정의: 시작 난이도 지수(base). 진행할수록 누적되어 점점 어려워짐. */
private enum class Level(val label: String, val base: Int) {
    EASY("쉬움", 0),     // 많이 진행하면 보통 수준에 도달
    MEDIUM("보통", 8),   // 많이 진행하면 어려움 수준에 도달
    HARD("어려움", 16)   // 계속 더 어렵게
}

/** 난이도 + 스테이지 → (격자 cols, rows, 목표 변 수). 진행할수록 격자·밀도 증가, 항상 풀림(엔진 보장). */
private fun paramsFor(level: Level, stage: Int): Triple<Int, Int, Int> {
    val d = level.base + (stage - 1)                       // 누적 난이도 지수
    val n = (4 + d / 6).coerceIn(4, 7)                     // 격자 4×4 ~ 7×7 (난이도 주축)
    val maxE = 2 * n * (n - 1)                             // 정사각 격자 최대 변 수
    val frac = (0.40 + d * 0.003).coerceAtMost(0.52)       // 변 밀도 40%→52%(생성 안정성 한계)
    val edges = (maxE * frac).toInt().coerceIn(6, maxE)
    return Triple(n, n, edges)
}

@Composable
private fun GameScreen() {
    var level by remember { mutableStateOf(Level.MEDIUM) }
    var seed by remember { mutableStateOf(System.currentTimeMillis()) }
    var stage by remember { mutableStateOf(1) }

    // 현재 퍼즐 (난이도/스테이지/시드 변경 시 재생성, 진행할수록 커짐)
    val puzzle = remember(level, seed, stage) {
        val (c, r, e) = paramsFor(level, stage)
        PuzzleEngine.generate(c, r, e, seed)
    }

    // 플레이어가 그린 노드 경로 / 사용한 변
    val path = remember(puzzle) { mutableStateListOf<Int>() }
    val usedEdges = remember(puzzle) { mutableStateListOf<Edge>() }
    var hintEdge by remember(puzzle) { mutableStateOf<Edge?>(null) }
    var won by remember(puzzle) { mutableStateOf(false) }
    // 잘못된 연결 시 빨간 플래시 트리거(증가할 때마다 한 번 깜빡)
    var errorPulse by remember(puzzle) { mutableStateOf(0) }

    fun resetDraw() { path.clear(); usedEdges.clear(); hintEdge = null; won = false }

    fun checkWin() {
        if (usedEdges.size == puzzle.edges.size &&
            usedEdges.toHashSet() == puzzle.edges.toHashSet()
        ) won = true
    }

    fun undo() {
        if (path.size >= 2) {
            val last = path.removeAt(path.size - 1)
            val prev = path.last()
            usedEdges.remove(Edge.of(prev, last))
            hintEdge = null; won = false
        } else resetDraw()
    }

    /** 솔버 정답 경로에서 아직 안 그린 다음 변을 하나 보여준다. */
    fun showHint() {
        val sol = puzzle.solution
        for (i in 0 until sol.size - 1) {
            val e = Edge.of(sol[i], sol[i + 1])
            if (e !in usedEdges) { hintEdge = e; return }
        }
        hintEdge = null
    }

    fun nextStage() { stage++; seed = System.currentTimeMillis() + stage }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "한붓그리기",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 26.sp, fontWeight = FontWeight.Bold
        )
        Text(
            "펜을 떼지 않고 모든 선을 한 번씩 지나가세요",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Level.values().forEach { lv ->
                FilterChip(
                    selected = lv == level,
                    onClick = {
                        if (lv != level) { level = lv; stage = 1; seed = System.currentTimeMillis() + lv.ordinal }
                    },
                    label = { Text(lv.label) }
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            "스테이지 ${stage} · 진행 ${usedEdges.size}/${puzzle.edges.size}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))

        BoardCanvas(
            puzzle = puzzle,
            path = path,
            usedEdges = usedEdges,
            hintEdge = hintEdge,
            won = won,
            errorPulse = errorPulse,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        )
                    )
                ),
            onMove = { from, to ->
                val e = Edge.of(from, to)
                if (puzzle.edges.contains(e) && !usedEdges.contains(e)) {
                    when {
                        path.isEmpty() -> { path.add(from); path.add(to) }
                        path.last() == from -> path.add(to)
                        else -> { errorPulse++; return@BoardCanvas }
                    }
                    usedEdges.add(e); hintEdge = null
                    checkWin()
                } else if (puzzle.edges.contains(e) && usedEdges.contains(e)) {
                    // 이미 그은 변을 다시 그으려 함 → 잘못된 연결 플래시
                    errorPulse++
                }
            }
        )

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { undo() }) { Text("되돌리기") }
            OutlinedButton(onClick = { resetDraw() }) { Text("다시") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showHint() }) { Text("힌트") }
            Button(onClick = { seed = System.currentTimeMillis() }) { Text("새 퍼즐") }
        }

        Spacer(Modifier.weight(1f))

        if (won) {
            WinBanner(onNext = { nextStage() })
        }
    }
}

/** 완성 팝업: 살짝 빛나는 배너 + 다음 스테이지. */
@Composable
private fun WinBanner(onNext: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "win")
    val glow by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "winGlow"
    )
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = glow),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "완성! 한 붓에 모두 그렸어요",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold, fontSize = 16.sp
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onNext) { Text("다음 스테이지") }
        }
    }
}

@Composable
private fun BoardCanvas(
    puzzle: Puzzle,
    path: List<Int>,
    usedEdges: List<Edge>,
    hintEdge: Edge?,
    won: Boolean,
    errorPulse: Int,
    modifier: Modifier,
    onMove: (from: Int, to: Int) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurf = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val faint = onSurf.copy(alpha = 0.16f)
    val hintColor = Color(0xFFFFB300)
    val accent = Brand.Accent
    val winColor = Color(0xFF66BB6A)
    val errorColor = Color(0xFFE5534B)
    val density = LocalDensity.current

    var pad by remember { mutableStateOf(0f) }
    var cell by remember { mutableStateOf(1f) }

    // 완성 시 경로를 따라 흐르는 빛(0→1 반복)
    val winTransition = rememberInfiniteTransition(label = "flow")
    val flow by winTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing)
        ),
        label = "flowPhase"
    )

    // 힌트 점선 흐름
    val dashPhase by winTransition.animateFloat(
        initialValue = 0f,
        targetValue = 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing)
        ),
        label = "dashPhase"
    )

    // 잘못된 연결 시 빨간 플래시 강도(errorPulse 가 바뀔 때 1→0 으로 잠깐 켜짐)
    val errorFlash = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(errorPulse) {
        if (errorPulse > 0) {
            errorFlash.snapTo(1f)
            errorFlash.animateTo(0f, animationSpec = tween(420))
        }
    }

    fun nodeCenter(n: Int): Offset {
        val r = n / puzzle.cols; val c = n % puzzle.cols
        return Offset(pad + c * cell, pad + r * cell)
    }

    fun nearestNode(p: Offset): Int? {
        var best = -1; var bestD = Float.MAX_VALUE
        for (n in 0 until puzzle.cols * puzzle.rows) {
            val ctr = nodeCenter(n)
            val d = hypot(p.x - ctr.x, p.y - ctr.y)
            if (d < bestD) { bestD = d; best = n }
        }
        return if (best >= 0 && bestD < cell * 0.42f) best else null
    }

    Canvas(
        modifier = modifier.pointerInput(puzzle) {
            var startNode = -1   // 드래그 시작 순간의 출발점을 고정(손가락 따라가지 않게)
            detectDragGestures(
                onDragStart = { off -> startNode = nearestNode(off) ?: -1 },
                onDragEnd = { startNode = -1 },
                onDragCancel = { startNode = -1 },
                onDrag = { change, _ ->
                    val cur = nearestNode(change.position) ?: return@detectDragGestures
                    val anchor = when {
                        path.isNotEmpty() -> path.last()
                        startNode >= 0 -> startNode
                        else -> return@detectDragGestures
                    }
                    if (anchor != cur) {
                        val ar = anchor / puzzle.cols; val ac = anchor % puzzle.cols
                        val cr = cur / puzzle.cols; val cc = cur % puzzle.cols
                        val adjacent = (ar == cr && abs(ac - cc) == 1) ||
                                (ac == cc && abs(ar - cr) == 1)
                        if (adjacent) onMove(anchor, cur)
                    }
                }
            )
        }
    ) {
        val w = size.minDimension
        val span = (maxOf(puzzle.cols, puzzle.rows) - 1).coerceAtLeast(1)
        pad = w * 0.5f / maxOf(puzzle.cols, puzzle.rows)
        cell = (w - 2 * pad) / span

        val strokeBase = with(density) { 6.dp.toPx() }

        // 1) 아직 안 그은 변(은은한 베이스) — 부드러운 둥근 끝
        for (e in puzzle.edges) {
            if (Edge.of(e.a, e.b) !in usedEdges) {
                drawEdge(nodeCenter(e.a), nodeCenter(e.b), faint, strokeBase)
            }
        }

        // 2) 힌트 변: 흐르는 점선(앰버)
        hintEdge?.let {
            drawDashedEdge(
                nodeCenter(it.a), nodeCenter(it.b),
                hintColor, strokeBase * 1.2f, dashPhase
            )
        }

        // 3) 이미 그은 경로: 글로우(반투명 굵게) + 본선(둥근 끝/조인)
        val strokePath = with(density) { 9.dp.toPx() }
        val baseLineColor = if (won) winColor else accent
        for (i in 0 until path.size - 1) {
            val a = nodeCenter(path[i]); val b = nodeCenter(path[i + 1])
            // 글로우(밑선)
            drawEdge(a, b, baseLineColor.copy(alpha = 0.28f), strokePath * 2.0f)
            // 본선
            drawEdge(a, b, baseLineColor, strokePath)
        }

        // 4) 완성 연출: 경로를 따라 흐르는 빛 구슬
        if (won && path.size >= 2) {
            drawWinFlow(path.map { nodeCenter(it) }, flow, winColor, strokePath, density)
        }

        // 5) 잘못된 연결 빨간 플래시(앵커 노드 주변 링)
        if (errorFlash.value > 0f) {
            val anchor = if (path.isNotEmpty()) path.last() else -1
            if (anchor >= 0) {
                val r = with(density) { 7.dp.toPx() } * (1.8f + errorFlash.value)
                drawCircle(
                    errorColor.copy(alpha = 0.55f * errorFlash.value),
                    radius = r, center = nodeCenter(anchor),
                    style = Stroke(width = with(density) { 3.dp.toPx() })
                )
            }
        }

        // 6) 노드: 입체감(글로우 → 테두리 → 채움 → 하이라이트)
        val dot = with(density) { 7.dp.toPx() }
        val startNodeId = path.firstOrNull() ?: -1
        val curNodeId = path.lastOrNull() ?: -1
        for (n in 0 until puzzle.cols * puzzle.rows) {
            val touched = puzzle.edges.any { it.a == n || it.b == n }
            if (!touched) continue
            val ctr = nodeCenter(n)
            val isStart = n == startNodeId
            val isCur = n == curNodeId
            drawNode(
                ctr, dot, onSurf, surface,
                isStart = isStart, isCur = isCur,
                accent = accent, won = won, winColor = winColor,
                density = density
            )
        }
    }
}

/** 은은한 베이스/일반 직선. */
private fun DrawScope.drawEdge(a: Offset, b: Offset, color: Color, stroke: Float) {
    drawLine(color = color, start = a, end = b, strokeWidth = stroke, cap = StrokeCap.Round)
}

/** 힌트용 흐르는 점선. */
private fun DrawScope.drawDashedEdge(a: Offset, b: Offset, color: Color, stroke: Float, phase: Float) {
    drawLine(
        color = color, start = a, end = b,
        strokeWidth = stroke, cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), phase)
    )
}

/**
 * 입체감 있는 노드.
 * - 글로우(시작/현재 노드만)
 * - 어두운 바깥 테두리 + 밝은 채움 + 좌상단 하이라이트
 */
private fun DrawScope.drawNode(
    center: Offset,
    baseR: Float,
    ink: Color,
    surface: Color,
    isStart: Boolean,
    isCur: Boolean,
    accent: Color,
    won: Boolean,
    winColor: Color,
    density: androidx.compose.ui.unit.Density
) {
    val emphasize = isStart || isCur
    val r = if (emphasize) baseR * 1.55f else baseR
    val fillColor = when {
        won -> winColor
        isCur -> accent
        isStart -> accent.copy(alpha = 0.85f)
        else -> ink
    }

    // 글로우(강조 노드)
    if (emphasize) {
        drawCircle(fillColor.copy(alpha = 0.25f), radius = r * 1.9f, center = center)
    }
    // 바깥 테두리(어둡게)
    drawCircle(Color(0xFF06141A), radius = r * 1.18f, center = center)
    // 채움
    drawCircle(fillColor, radius = r, center = center)
    // 좌상단 하이라이트(입체감)
    drawCircle(
        Color.White.copy(alpha = 0.45f),
        radius = r * 0.36f,
        center = Offset(center.x - r * 0.32f, center.y - r * 0.32f)
    )
    // 시작 노드 외곽 링
    if (isStart && !isCur) {
        drawCircle(
            accent, radius = r * 1.45f, center = center,
            style = Stroke(width = with(density) { 2.dp.toPx() })
        )
    }
}

/**
 * 완성 연출: 경로 전체 길이를 따라 빛 구슬이 흐르는 효과.
 * flow(0..1)를 따라 누적 길이 기준 위치를 계산해 글로우 점을 찍는다.
 */
private fun DrawScope.drawWinFlow(
    pts: List<Offset>,
    flow: Float,
    color: Color,
    stroke: Float,
    density: androidx.compose.ui.unit.Density
) {
    if (pts.size < 2) return
    // 누적 거리
    val seg = ArrayList<Float>(pts.size - 1)
    var total = 0f
    for (i in 0 until pts.size - 1) {
        val d = hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y)
        seg.add(d); total += d
    }
    if (total <= 0f) return

    // 3개의 빛 구슬이 일정 간격으로 흐름
    val orbCount = 3
    for (k in 0 until orbCount) {
        val t = ((flow + k.toFloat() / orbCount) % 1f) * total
        var acc = 0f
        var pos = pts.last()
        for (i in seg.indices) {
            if (t <= acc + seg[i] || i == seg.size - 1) {
                val local = if (seg[i] > 0f) ((t - acc) / seg[i]).coerceIn(0f, 1f) else 0f
                pos = Offset(
                    pts[i].x + (pts[i + 1].x - pts[i].x) * local,
                    pts[i].y + (pts[i + 1].y - pts[i].y) * local
                )
                break
            }
            acc += seg[i]
        }
        val orbR = with(density) { 6.dp.toPx() }
        drawCircle(color.copy(alpha = 0.35f), radius = orbR * 2.2f, center = pos)
        drawCircle(Color.White.copy(alpha = 0.9f), radius = orbR, center = pos)
    }
}
