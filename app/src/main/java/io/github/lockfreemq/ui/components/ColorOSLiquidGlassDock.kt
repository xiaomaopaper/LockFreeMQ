package io.github.lockfreemq.ui.components

import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lockfreemq.ui.theme.ColorOSTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * ColorOS 17 液态玻璃悬浮底栏（移植自 v3.1 晶莹高光胶囊定稿规范）：
 * 1. 高通透中性毛玻璃外槽（浅色 0.62 -> 0.50，深色 0.68 -> 0.60，带 1.5dp 顶部内高光）
 * 2. 晶莹纯白高光浮雕滑块（严格禁止淡蓝平铺底块；强调色仅作用于激活态图标与文字）
 * 3. 100% 不透明前景色（浅色 #5B6472，深色 #A1A8B3），彻底杜绝发雾变浅
 * 4. 长按 >= 240ms 触发光学液态玻璃放大镜（二阶阻尼弹簧 k=420, c=28 + AGSL 折射棱镜色散 + 四边 24dp 安全外扩防阴影硬切）
 * 5. COUI 触觉反馈：进入放大镜 14ms 震动 + 跨 Tab 中心 8ms 微震动
 */

private const val LONG_PRESS_MS = 240L
private const val MOVE_CANCEL_DP = 12f
private const val PAD_DP = 24f

// AGSL optical liquid glass droplet shader (ported from v3.1 WebGL1 FS_SRC)
private const val LIQUID_DROPLET_AGSL = """
uniform float2 u_canvasSize;
uniform float2 u_dropCenter;
uniform float2 u_dropSize;
uniform float u_isDark;
uniform float2 u_touchPos;

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

half4 main(float2 fragCoord) {
    float2 halfSize = u_dropSize * 0.5;
    float2 centered = fragCoord - u_dropCenter;
    float radius = min(halfSize.x, halfSize.y);
    float sd = sdRoundedRect(centered, halfSize, radius);

    // 铁律 11：在 sd = 19.0 (< 24px 安全留白) 内通过 smoothstep 平滑归零，杜绝光场阴影硬切
    if (sd > 19.0) {
        return half4(0.0);
    }

    if (sd > 0.85) {
        float fade = smoothstep(19.0, 1.5, sd);
        float shadowAlpha = exp(-sd * 0.22) * fade * mix(0.20, 0.42, u_isDark);
        float3 shCol = mix(float3(0.06, 0.10, 0.20), float3(0.0), u_isDark);
        return half4(shCol * shadowAlpha, shadowAlpha);
    }

    // 高通透中性玻璃基底（锁定 glassAlpha = 0.62 / 0.58，防发雾）
    float3 darkGlassBase = float3(0.14, 0.15, 0.18);
    float3 glassRgb = mix(float3(0.985, 0.99, 1.0), darkGlassBase, u_isDark);
    float glassAlpha = mix(0.62, 0.58, u_isDark);

    // 边缘曲面高光与顶部高光
    float rimT = 1.0 - smoothstep(0.0, 10.0, -min(sd, 0.0));
    float topSheen = smoothstep(halfSize.y * 0.25, -halfSize.y, centered.y) * mix(0.28, 0.20, u_isDark);
    float rimSpec = rimT * rimT * mix(0.62, 0.38, u_isDark);

    // 四角棱镜色散（青蓝 + 粉紫光谱折射）
    float cornerPrism = clamp(abs(centered.x * centered.y) / max(halfSize.x * halfSize.y, 1.0), 0.0, 1.0);
    float3 prismColor = (centered.x * centered.y > 0.0) ? float3(0.32, 0.80, 1.0) : float3(0.98, 0.46, 0.78);
    glassRgb += prismColor * rimT * cornerPrism * mix(0.28, 0.38, u_isDark);

    // 柔和内阴影
    float innerShadow = 1.0 - smoothstep(0.0, 6.0, -min(sd, 0.0));
    glassRgb -= float3(innerShadow * innerShadow * mix(0.05, 0.14, u_isDark));

    // 触控点径向高光
    float touchDist = distance(fragCoord, u_touchPos);
    float touchGlow = smoothstep(90.0, 20.0, touchDist) * mix(0.24, 0.16, u_isDark);
    glassRgb += float3(topSheen + rimSpec + touchGlow);

    // 1.5px 晶莹亮边
    float borderLine = smoothstep(-2.2, -0.35, sd);
    float3 borderCol = mix(float3(1.0), float3(0.84, 0.88, 0.96), u_isDark);
    glassRgb = mix(glassRgb, borderCol, borderLine * mix(0.92, 0.58, u_isDark));

    float edgeMix = 1.0 - smoothstep(-0.75, 0.75, sd);
    float finalA = glassAlpha * edgeMix;
    float3 clampedRgb = clamp(glassRgb, 0.0, 1.0);
    return half4(clampedRgb * finalA, finalA);
}
"""

private fun triggerHaptic(context: Context, durationMs: Long) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(
            VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    }
}

@Composable
fun ColorOSLiquidGlassDock(
    tabs: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = ColorOSTheme.palette
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val padPx = with(density) { PAD_DP.dp.toPx() }
    val moveCancelPx = with(density) { MOVE_CANCEL_DP.dp.toPx() }
    val innerPadDp = 5.dp
    val dockHeightDp = 62.dp

    // 100% 不透明前景色（铁律 10：杜绝半透明导致的发雾变浅）
    val inactiveColor = if (isDark) Color(0xFFA1A8B3) else Color(0xFF5B6472)
    val accentColor = palette.primary

    var dockSize by remember { mutableStateOf(IntSize.Zero) }
    var isPressing by remember { mutableStateOf(false) }
    var isMagnifying by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Zero) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }

    // 二阶阻尼弹簧状态（k = 420, c = 28，严格对齐 v3.1 参数表）
    var springCx by remember { mutableFloatStateOf(0f) }
    var springVx by remember { mutableFloatStateOf(0f) }
    var targetCx by remember { mutableFloatStateOf(0f) }
    var springW by remember { mutableFloatStateOf(0f) }
    var springVw by remember { mutableFloatStateOf(0f) }
    var targetW by remember { mutableFloatStateOf(0f) }

    val capsuleScale by animateFloatAsState(
        targetValue = if (isPressing && !isMagnifying) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "capsuleScale",
    )

    val glowAlpha by animateFloatAsState(
        targetValue = if (isPressing || isMagnifying) 1f else 0f,
        animationSpec = tween(180),
        label = "glowAlpha",
    )

    // Real-time 2nd-order spring physics loop during magnifying mode
    LaunchedEffect(isMagnifying) {
        if (!isMagnifying) return@LaunchedEffect
        var lastNanos = 0L
        while (isMagnifying) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.032f)
                lastNanos = frameNanos

                val k = 420f
                val c = 28f
                springVx += (k * (targetCx - springCx) - c * springVx) * dt
                springCx += springVx * dt
                springVw += (k * (targetW - springW) - c * springVw) * dt
                springW += springVw * dt
            }
        }
    }

    val agslShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_DROPLET_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    // 外槽高通透中性毛玻璃渐变（v3.1 规范）
    val capsuleBrush = if (isDark) {
        Brush.verticalGradient(
            listOf(Color(0xAD26282E), Color(0x9916181C))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0x9EFFFFFF), Color(0x80F6F8FC))
        )
    }
    val capsuleBorderColor = if (isDark) Color(0x26FFFFFF) else Color(0xD1FFFFFF)
    val capsuleTopHighlight = if (isDark) Color(0x29FFFFFF) else Color(0xEBFFFFFF)

    // 晶莹纯白高光浮雕滑块渐变（铁律 12：严禁淡蓝平铺底块）
    val indicatorBrush = if (isDark) {
        Brush.verticalGradient(
            listOf(Color(0x2EFFFFFF), Color(0x1AFFFFFF))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xF7FFFFFF), Color(0xE6F8FAFD))
        )
    }
    val indicatorBorderColor = if (isDark) Color(0x38FFFFFF) else Color(0xFAFFFFFF)

    // 外层居中容器（Flexbox / Box 居中，允许四边 24dp 阴影完整溢出不裁切）
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(dockHeightDp)
                .graphicsLayer {
                    scaleX = capsuleScale
                    scaleY = capsuleScale
                    clip = false // 铁律 11：禁止裁切外扩光场阴影
                }
                .onSizeChanged { dockSize = it }
                .pointerInput(tabs.size, selectedIndex) {
                    var pressJob: Job? = null
                    awaitPointerEventScope {
                        while (true) {
                            val downEvent = awaitPointerEvent(PointerEventPass.Main)
                            val downChange = downEvent.changes.firstOrNull { it.pressed } ?: continue
                            val startPos = downChange.position
                            touchPos = startPos
                            isPressing = true

                            val w = dockSize.width.toFloat().coerceAtLeast(1f)
                            val padInner = innerPadDp.toPx()
                            val slotW = (w - padInner * 2f) / tabs.size.coerceAtLeast(1)

                            fun indexForX(x: Float): Int {
                                return ((x - padInner) / slotW).toInt().coerceIn(0, tabs.lastIndex)
                            }

                            fun clampedCenterForX(x: Float, lensW: Float): Float {
                                val minCx = lensW / 2f + 2f
                                val maxCx = (w - lensW / 2f - 2f).coerceAtLeast(minCx)
                                return x.coerceIn(minCx, maxCx)
                            }

                            pressJob?.cancel()
                            pressJob = scope.launch {
                                delay(LONG_PRESS_MS)
                                if (isPressing) {
                                    val lensW = slotW + 14.dp.toPx()
                                    val cx = clampedCenterForX(touchPos.x, lensW)
                                    springCx = cx
                                    targetCx = cx
                                    springW = lensW
                                    targetW = lensW
                                    springVx = 0f
                                    springVw = 0f
                                    hoveredIndex = indexForX(touchPos.x)
                                    isMagnifying = true
                                    triggerHaptic(context, 14L)
                                }
                            }

                            var cancelled = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull() ?: break
                                touchPos = change.position

                                if (!change.pressed) {
                                    // Finger lifted
                                    pressJob?.cancel()
                                    pressJob = null
                                    val wasMagnifying = isMagnifying
                                    isPressing = false
                                    isMagnifying = false

                                    if (wasMagnifying) {
                                        val finalIdx = indexForX(change.position.x)
                                        onSelect(finalIdx)
                                    } else if (!cancelled) {
                                        val tappedIdx = indexForX(change.position.x)
                                        onSelect(tappedIdx)
                                    }
                                    break
                                } else {
                                    if (!isMagnifying) {
                                        if (hypot(change.position.x - startPos.x, change.position.y - startPos.y) > moveCancelPx) {
                                            pressJob?.cancel()
                                            pressJob = null
                                            cancelled = true
                                        }
                                    } else {
                                        change.consume()
                                        val lensW = slotW + 14.dp.toPx()
                                        targetW = lensW
                                        targetCx = clampedCenterForX(change.position.x, lensW)
                                        val idx = indexForX(change.position.x)
                                        if (idx != hoveredIndex) {
                                            hoveredIndex = idx
                                            triggerHaptic(context, 8L)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            // 1. 高通透毛玻璃外槽本体
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (isDark) 20.dp else 14.dp,
                        shape = RoundedCornerShape(999.dp),
                        ambientColor = if (isDark) Color(0x99000000) else Color(0x220F172A),
                        spotColor = if (isDark) Color(0x99000000) else Color(0x220F172A),
                    )
                    .clip(RoundedCornerShape(999.dp))
                    .background(capsuleBrush)
                    .border(1.dp, capsuleBorderColor, RoundedCornerShape(999.dp))
                    .drawWithContent {
                        drawContent()
                        // 顶部 1.5dp 白色内高光边
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to capsuleTopHighlight,
                                0.22f to Color.Transparent,
                            ),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                        // 触控径向高光（.cos16-touch-glow）
                        if (glowAlpha > 0.01f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = (if (isDark) 0.20f else 0.42f) * glowAlpha),
                                        Color.Transparent,
                                    ),
                                    center = touchPos,
                                    radius = 64.dp.toPx(),
                                ),
                                radius = 64.dp.toPx(),
                                center = touchPos,
                            )
                        }
                    }
            )

            // 2. 晶莹纯白高光浮雕滑块 + Tab 按钮（非放大态显示，放大态自动隐去防重影）
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadDp)
                    .graphicsLayer {
                        // 铁律 2 & 4：长按放大时隐藏静态滑块，松手立即恢复 100% 可见
                        alpha = if (isMagnifying) 0.35f else 1f
                    }
            ) {
                val slotWidth = maxWidth / tabs.size.coerceAtLeast(1)
                val indicatorOffset by animateDpAsState(
                    targetValue = slotWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "crystalPillOffset",
                )

                // 静态晶莹纯白高光浮雕胶囊（铁律 12）
                if (!isMagnifying) {
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(slotWidth)
                            .fillMaxHeight()
                            .shadow(
                                elevation = if (isDark) 6.dp else 5.dp,
                                shape = RoundedCornerShape(999.dp),
                                ambientColor = if (isDark) Color(0x6B000000) else Color(0x1A0F172A),
                                spotColor = if (isDark) Color(0x6B000000) else Color(0x1A0F172A),
                            )
                            .clip(RoundedCornerShape(999.dp))
                            .background(indicatorBrush)
                            .border(1.dp, indicatorBorderColor, RoundedCornerShape(999.dp))
                            .drawBehind {
                                // 顶部 1dp 晶莹内亮边
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = if (isDark) 0.26f else 1.0f),
                                        0.3f to Color.Transparent,
                                    ),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                            }
                    )
                }

                // 底栏 Tab 项（激活态仅图标与文字高亮，未激活态 100% 实色灰）
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = index == selectedIndex
                        val itemColor by animateColorAsState(
                            targetValue = if (isSelected) accentColor else inactiveColor,
                            animationSpec = tween(180),
                            label = "dockItemColor",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = itemColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                color = itemColor,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // 3. 长按光学液态玻璃放大镜层（四边外扩 24dp，AGSL 折射棱镜色散 + 1.20x 居中放大）
            if (isMagnifying && dockSize.width > 0 && dockSize.height > 0) {
                val cwPx = dockSize.width + padPx * 2f
                val chPx = dockSize.height + padPx * 2f
                val stretch = (abs(springVx) / 2800f).coerceAtMost(0.10f)
                val dropWPx = (springW * (1f + stretch)).coerceAtLeast(48f)
                val dropHPx = ((dockSize.height + with(density) { 8.dp.toPx() }) * (1f - stretch * 0.5f))
                val dropCxCanvas = springCx + padPx
                val dropCyCanvas = chPx * 0.5f

                // 四边外扩 24dp 画布（绝不硬切光场阴影）
                Canvas(
                    modifier = Modifier
                        .offset { IntOffset(-padPx.roundToInt(), -padPx.roundToInt()) }
                        .size(
                            width = with(density) { cwPx.toDp() },
                            height = with(density) { chPx.toDp() },
                        )
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
                        agslShader.setFloatUniform("u_canvasSize", size.width, size.height)
                        agslShader.setFloatUniform("u_dropCenter", dropCxCanvas, dropCyCanvas)
                        agslShader.setFloatUniform("u_dropSize", dropWPx, dropHPx)
                        agslShader.setFloatUniform("u_isDark", if (isDark) 1f else 0f)
                        agslShader.setFloatUniform("u_touchPos", touchPos.x + padPx, touchPos.y + padPx)
                        drawRect(brush = ShaderBrush(agslShader), size = size)
                    } else {
                        // Canvas 2D fallback for Android 12
                        val topLeft = Offset(dropCxCanvas - dropWPx / 2f, dropCyCanvas - dropHPx / 2f)
                        val r = dropHPx / 2f
                        drawRoundRect(
                            color = if (isDark) Color(0xDB262A34) else Color(0xE6FFFFFF),
                            topLeft = topLeft,
                            size = Size(dropWPx, dropHPx),
                            cornerRadius = CornerRadius(r, r),
                        )
                        drawRoundRect(
                            color = if (isDark) Color(0x80D6E0F5) else Color(0xEBFFFFFF),
                            topLeft = topLeft,
                            size = Size(dropWPx, dropHPx),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                }

                // 透镜内部 1.20x 放大高亮当前悬停 Tab（无重影、高对比度）
                val hoveredTab = tabs[hoveredIndex.coerceIn(0, tabs.lastIndex)]
                val lensContentColor = if (isDark) Color.White else accentColor
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (springCx - dropWPx / 2f).roundToInt(),
                                y = ((dockSize.height - dropHPx) / 2f).roundToInt(),
                            )
                        }
                        .size(
                            width = with(density) { dropWPx.toDp() },
                            height = with(density) { dropHPx.toDp() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.graphicsLayer {
                            scaleX = 1.20f
                            scaleY = 1.20f
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = hoveredTab.icon,
                            contentDescription = hoveredTab.label,
                            tint = lensContentColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = hoveredTab.label,
                            color = lensContentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
