package io.github.lockfreemq.ui.components

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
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
 * 真·液态玻璃悬浮底栏（融合「底栏液态玻璃」v0.2.3 RenderEffect + AGSL 折射色散引擎
 * 与 ColorOS 17 v3.1 晶莹高光胶囊设计规范）：
 *
 * 1. 实时捕获底层滚动内容（GraphicsLayer）→ Android 原生 RenderEffect 高斯模糊 + 饱和度增强
 *    + AGSL 曲面折射着色器（CAPSULE_REFRACT_AGSL），背景卡片与文字穿过玻璃边缘时实时折射弯曲。
 * 2. 静态选中态采用晶莹纯白高光浮雕胶囊（浅色纯白微渐变 + 1dp 亮白描边；深色通透微光玻璃）。
 * 3. 长按 >= 200ms 或横向拖拽触发液态玻璃水滴放大镜：
 *    - 二阶阻尼弹簧（k=420, c=28）+ 速度拉伸形变
 *    - RenderEffect.createRuntimeShaderEffect(DROPLET_DISPERSION_AGSL, "content")
 *      对实时背景与 1.20x 放大后的 Tab 内容进行 7 波段光谱色散折射（红橙黄绿青蓝紫）
 *    - INNER_SHADOW_AGSL 内阴影景深 + TOUCH_GLOW_AGSL 触控径向高光
 *    - COUI 触觉反馈（进入 14ms + 跨项 8ms 微震动）
 */

private const val LONG_PRESS_MS = 200L
private const val DRAG_TRIGGER_DP = 10f

// 1. 触控径向高光（参考「底栏液态玻璃」Shader #1201）
private const val TOUCH_GLOW_AGSL = """
uniform float2 size;
uniform float alpha;
uniform float radius;
uniform float2 position;
half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.45, dist);
    half a = half(alpha * intensity);
    return half4(a, a, a, a);
}
"""

// 2. 玻璃内阴影景深（参考「底栏液态玻璃」Shader #1202）
private const val INNER_SHADOW_AGSL = """
uniform float2 size;
uniform float radius;
uniform float blur;
uniform float alpha;
float sdRoundedRect(float2 coord, float2 halfSize, float r) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    float outside = length(max(cornerCoord, 0.0)) - r;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float sd = sdRoundedRect(coord - halfSize, halfSize, radius);
    float t = 1.0 - smoothstep(0.0, blur, -sd);
    half a = half(alpha * t * t);
    return half4(0.0, 0.0, 0.0, a);
}
"""

// 3. 外槽曲面光学折射（参考「底栏液态玻璃」Shader #1203）
private const val CAPSULE_REFRACT_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        return (coord.y <= 0.0) ? radii.y : radii.z;
    } else {
        return (coord.y <= 0.0) ? radii.x : radii.w;
    }
}
float sdRoundedRect(float2 coord, float2 halfSize, float r) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    float outside = length(max(cornerCoord, 0.0)) - r;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}
float2 gradSdRoundedRect(float2 coord, float2 halfSize, float r) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 m = max(cornerCoord, 0.0);
        return sign(coord) * (m / max(length(m), 0.0001));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}
float circleMap(float x) {
    float cx = clamp(x, 0.0, 1.0);
    return 1.0 - sqrt(max(0.0, 1.0 - cx * cx));
}
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);
    float d = circleMap(1.0 - (-sd) / max(refractionHeight, 0.001)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 centerDir = centeredCoord / max(length(centeredCoord), 0.0001);
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * centerDir);
    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}
"""

// 4. 水滴放大镜 7 波段光谱色散折射（参考「底栏液态玻璃」Shader #1204）
private const val DROPLET_DISPERSION_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        return (coord.y <= 0.0) ? radii.y : radii.z;
    } else {
        return (coord.y <= 0.0) ? radii.x : radii.w;
    }
}
float sdRoundedRect(float2 coord, float2 halfSize, float r) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    float outside = length(max(cornerCoord, 0.0)) - r;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}
float2 gradSdRoundedRect(float2 coord, float2 halfSize, float r) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 m = max(cornerCoord, 0.0);
        return sign(coord) * (m / max(length(m), 0.0001));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}
float circleMap(float x) {
    float cx = clamp(x, 0.0, 1.0);
    return 1.0 - sqrt(max(0.0, 1.0 - cx * cx));
}
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);
    float d = circleMap(1.0 - (-sd) / max(refractionHeight, 0.001)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 centerDir = centeredCoord / max(length(centeredCoord), 0.0001);
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * centerDir);
    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / max(halfSize.x * halfSize.y, 1.0));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);
    half4 red    = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;    color.a += red.a / 7.0;
    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5; color.g += orange.g / 7.0; color.a += orange.a / 7.0;
    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5; color.g += yellow.g / 3.5; color.a += yellow.a / 7.0;
    half4 green  = content.eval(refractedCoord);
    color.g += green.g / 3.5;  color.a += green.a / 7.0;
    half4 cyan   = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;   color.b += cyan.b / 3.0;   color.a += cyan.a / 7.0;
    half4 blue   = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;   color.a += blue.a / 7.0;
    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0; color.b += purple.b / 3.0; color.a += purple.a / 7.0;
    return color;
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
    backdropLayer: GraphicsLayer,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = ColorOSTheme.palette
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val innerPadDp = 5.dp
    val dockHeightDp = 64.dp
    val dragTriggerPx = with(density) { DRAG_TRIGGER_DP.dp.toPx() }
    val blurPx = with(density) { 18.dp.toPx() }
    val capsuleRefractHeightPx = with(density) { 14.dp.toPx() }
    val capsuleRefractAmountPx = with(density) { -12.dp.toPx() }
    val dropletRefractHeightPx = with(density) { 17.5.dp.toPx() }
    val dropletRefractAmountPx = with(density) { -15.dp.toPx() }

    // 100% 不透明前景色（杜绝发雾变浅）
    val inactiveColor = if (isDark) Color(0xFFB6BDC8) else Color(0xFF535D6B)
    val accentColor = palette.primary

    var dockSize by remember { mutableStateOf(IntSize.Zero) }
    var dockTopLeftInRoot by remember { mutableStateOf(Offset.Zero) }
    var isPressing by remember { mutableStateOf(false) }
    var isMagnifying by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Zero) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }

    // 二阶阻尼弹簧（k=420, c=28）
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
        animationSpec = tween(160),
        label = "glowAlpha",
    )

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

    // 编译 Android 13+ 原生 AGSL 着色器
    val capsuleRefractShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(CAPSULE_REFRACT_AGSL) }.getOrNull()
        } else null
    }
    val dropletDispersionShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(DROPLET_DISPERSION_AGSL) }.getOrNull()
        } else null
    }
    val innerShadowShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(INNER_SHADOW_AGSL) }.getOrNull()
        } else null
    }
    val touchGlowShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(TOUCH_GLOW_AGSL) }.getOrNull()
        } else null
    }

    // 构建外槽实时 RenderEffect 链：模糊 -> 提饱和 -> 曲面边缘折射
    val capsuleRenderEffect = remember(dockSize, blurPx, capsuleRefractShader) {
        if (dockSize.width <= 0 || dockSize.height <= 0) return@remember null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@remember null

        val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        val satMatrix = ColorMatrix().apply { setToSaturation(1.85f) }
        val satEffect = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
        val frosted = RenderEffect.createChainEffect(satEffect, blurEffect)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && capsuleRefractShader != null) {
            val w = dockSize.width.toFloat()
            val h = dockSize.height.toFloat()
            val r = h * 0.5f
            capsuleRefractShader.setFloatUniform("size", w, h)
            capsuleRefractShader.setFloatUniform("offset", 0f, 0f)
            capsuleRefractShader.setFloatUniform("cornerRadii", r, r, r, r)
            capsuleRefractShader.setFloatUniform("refractionHeight", capsuleRefractHeightPx)
            capsuleRefractShader.setFloatUniform("refractionAmount", capsuleRefractAmountPx)
            capsuleRefractShader.setFloatUniform("depthEffect", 0.25f)
            val refractEffect = RenderEffect.createRuntimeShaderEffect(capsuleRefractShader, "content")
            RenderEffect.createChainEffect(refractEffect, frosted).asComposeRenderEffect()
        } else {
            frosted.asComposeRenderEffect()
        }
    }

    // 外槽高通透玻璃轻染色层（让实时折射背景清晰透出）
    val glassWashBrush = if (isDark) {
        Brush.verticalGradient(listOf(Color(0x7A24262E), Color(0x6616181F)))
    } else {
        Brush.verticalGradient(listOf(Color(0x7AFFFFFF), Color(0x5CF4F7FC)))
    }
    val capsuleBorderColor = if (isDark) Color(0x33FFFFFF) else Color(0xDCFFFFFF)
    val capsuleTopHighlight = if (isDark) Color(0x33FFFFFF) else Color(0xF2FFFFFF)

    // 静态选中晶莹纯白高光浮雕滑块（严禁淡蓝平铺底块）
    val indicatorBrush = if (isDark) {
        Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x1CFFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xF5FFFFFF), Color(0xE0F6F9FD)))
    }
    val indicatorBorderColor = if (isDark) Color(0x45FFFFFF) else Color(0xFAFFFFFF)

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
                    clip = false
                }
                .onSizeChanged { dockSize = it }
                .onGloballyPositioned { coords ->
                    dockTopLeftInRoot = coords.positionInRoot()
                }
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

                            fun indexForX(x: Float): Int =
                                ((x - padInner) / slotW).toInt().coerceIn(0, tabs.lastIndex)

                            fun clampedCenterForX(x: Float, lensW: Float): Float {
                                val minCx = lensW / 2f + 2f
                                val maxCx = (w - lensW / 2f - 2f).coerceAtLeast(minCx)
                                return x.coerceIn(minCx, maxCx)
                            }

                            fun startMagnifier(atX: Float) {
                                if (isMagnifying) return
                                val lensW = slotW + 16.dp.toPx()
                                val cx = clampedCenterForX(atX, lensW)
                                springCx = cx
                                targetCx = cx
                                springW = lensW
                                targetW = lensW
                                springVx = 0f
                                springVw = 0f
                                hoveredIndex = indexForX(atX)
                                isMagnifying = true
                                triggerHaptic(context, 14L)
                            }

                            pressJob?.cancel()
                            pressJob = scope.launch {
                                delay(LONG_PRESS_MS)
                                if (isPressing) {
                                    startMagnifier(touchPos.x)
                                }
                            }

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull() ?: break
                                touchPos = change.position

                                if (!change.pressed) {
                                    pressJob?.cancel()
                                    pressJob = null
                                    val wasMagnifying = isMagnifying
                                    isPressing = false
                                    isMagnifying = false

                                    val targetIdx = indexForX(change.position.x)
                                    if (wasMagnifying || hypot(change.position.x - startPos.x, change.position.y - startPos.y) <= dragTriggerPx * 2f) {
                                        onSelect(targetIdx)
                                    }
                                    break
                                } else {
                                    val dx = abs(change.position.x - startPos.x)
                                    val dy = abs(change.position.y - startPos.y)
                                    if (!isMagnifying && dx > dragTriggerPx && dx > dy) {
                                        // 横向滑动直接进入液态玻璃水滴拖拽，手感更跟手
                                        pressJob?.cancel()
                                        pressJob = null
                                        startMagnifier(change.position.x)
                                    }
                                    if (isMagnifying) {
                                        change.consume()
                                        val lensW = slotW + 16.dp.toPx()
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
            // 1. 真·实时折射液态毛玻璃外槽
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (isDark) 22.dp else 16.dp,
                        shape = RoundedCornerShape(999.dp),
                        ambientColor = if (isDark) Color(0xAA000000) else Color(0x240F172A),
                        spotColor = if (isDark) Color(0xAA000000) else Color(0x240F172A),
                    )
                    .clip(RoundedCornerShape(999.dp))
            ) {
                // 1a. 实时采集的底层页面 + RenderEffect（高斯模糊 + 提饱和 + AGSL 边缘折射）
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            renderEffect = capsuleRenderEffect
                            clip = true
                            shape = RoundedCornerShape(999.dp)
                        }
                ) {
                    translate(left = -dockTopLeftInRoot.x, top = -dockTopLeftInRoot.y) {
                        drawLayer(backdropLayer)
                    }
                }

                // 1b. 高通透玻璃洗色层 + AGSL 内阴影景深 + 触控高光 + 顶部 1.5dp 晶莹内高光边
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(glassWashBrush)
                        .border(1.dp, capsuleBorderColor, RoundedCornerShape(999.dp))
                        .drawWithContent {
                            drawContent()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && innerShadowShader != null) {
                                innerShadowShader.setFloatUniform("size", size.width, size.height)
                                innerShadowShader.setFloatUniform("radius", size.height * 0.5f)
                                innerShadowShader.setFloatUniform("blur", 10.dp.toPx())
                                innerShadowShader.setFloatUniform("alpha", if (isDark) 0.24f else 0.08f)
                                drawRect(brush = ShaderBrush(innerShadowShader))
                            }
                            if (glowAlpha > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && touchGlowShader != null) {
                                touchGlowShader.setFloatUniform("size", size.width, size.height)
                                touchGlowShader.setFloatUniform("alpha", (if (isDark) 0.22f else 0.42f) * glowAlpha)
                                touchGlowShader.setFloatUniform("radius", 64.dp.toPx())
                                touchGlowShader.setFloatUniform("position", touchPos.x, touchPos.y)
                                drawRect(brush = ShaderBrush(touchGlowShader))
                            }
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    0f to capsuleTopHighlight,
                                    0.25f to Color.Transparent,
                                ),
                                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                )
            }

            // 2. 静态晶莹纯白高光浮雕滑块 + Tab 图标文字层
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadDp)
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
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = if (isDark) 0.28f else 1.0f),
                                        0.3f to Color.Transparent,
                                    ),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                            }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = index == selectedIndex && !isMagnifying
                        val itemColor by animateColorAsState(
                            targetValue = if (isSelected) accentColor else inactiveColor,
                            animationSpec = tween(160),
                            label = "dockItemColor",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    // 透镜正下方的静态文字淡出，由透镜内 1.20x 折射层接管防重影
                                    alpha = if (isMagnifying && index == hoveredIndex) 0f else 1f
                                },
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

            // 3. 长按 / 拖拽真·光学液态水滴放大镜（AGSL 7 波段色散 RenderEffect 实时折射背景 + 1.20x 放大图标）
            if (isMagnifying && dockSize.width > 0 && dockSize.height > 0) {
                val stretch = (abs(springVx) / 2800f).coerceAtMost(0.10f)
                val dropWPx = (springW * (1f + stretch)).coerceAtLeast(with(density) { 64.dp.toPx() })
                val dropHPx = ((dockSize.height + with(density) { 10.dp.toPx() }) * (1f - stretch * 0.5f))
                val dropLeftPx = springCx - dropWPx / 2f
                val dropTopPx = (dockSize.height - dropHPx) / 2f

                val dropletEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && dropletDispersionShader != null) {
                    val r = dropHPx * 0.5f
                    dropletDispersionShader.setFloatUniform("size", dropWPx, dropHPx)
                    dropletDispersionShader.setFloatUniform("offset", 0f, 0f)
                    dropletDispersionShader.setFloatUniform("cornerRadii", r, r, r, r)
                    dropletDispersionShader.setFloatUniform("refractionHeight", dropletRefractHeightPx)
                    dropletDispersionShader.setFloatUniform("refractionAmount", dropletRefractAmountPx)
                    dropletDispersionShader.setFloatUniform("depthEffect", 0.35f)
                    dropletDispersionShader.setFloatUniform("chromaticAberration", 1.45f)
                    RenderEffect.createRuntimeShaderEffect(dropletDispersionShader, "content").asComposeRenderEffect()
                } else null

                val hoveredTab = tabs[hoveredIndex.coerceIn(0, tabs.lastIndex)]
                val lensContentColor = if (isDark) Color.White else accentColor

                Box(
                    modifier = Modifier
                        .offset { IntOffset(dropLeftPx.roundToInt(), dropTopPx.roundToInt()) }
                        .size(
                            width = with(density) { dropWPx.toDp() },
                            height = with(density) { dropHPx.toDp() },
                        )
                        .shadow(
                            elevation = if (isDark) 20.dp else 14.dp,
                            shape = RoundedCornerShape(999.dp),
                            ambientColor = if (isDark) Color(0xAA000000) else Color(0x2E0F172A),
                            spotColor = if (isDark) Color(0xAA000000) else Color(0x2E0F172A),
                        )
                        .clip(RoundedCornerShape(999.dp))
                ) {
                    // 3a. 经过 7 波段光谱色散折射的实时背景 + 1.20x 放大 Tab 内容
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                renderEffect = dropletEffect
                                clip = true
                                shape = RoundedCornerShape(999.dp)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // 底层真实画面（轻微 1.12x 放大后被 AGSL 边缘折射 + 色散）
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            translate(
                                left = -(dockTopLeftInRoot.x + dropLeftPx),
                                top = -(dockTopLeftInRoot.y + dropTopPx),
                            ) {
                                drawLayer(backdropLayer)
                            }
                        }

                        // 通透中性玻璃基底（浅色 0.58 / 深色 0.54，既通透又能衬托文字）
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (isDark) Color(0x8A1E2028) else Color(0x94FFFFFF)
                                )
                        )

                        // 1.20x 居中放大 Tab（同样穿过 7 波段色散边缘）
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

                    // 3b. 水滴表层内阴影 + 顶部镜面高光 + 1.5dp 晶莹亮边
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(
                                width = 1.2.dp,
                                color = if (isDark) Color(0x73D6E0F5) else Color(0xF0FFFFFF),
                                shape = RoundedCornerShape(999.dp),
                            )
                            .drawWithContent {
                                drawContent()
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && innerShadowShader != null) {
                                    innerShadowShader.setFloatUniform("size", size.width, size.height)
                                    innerShadowShader.setFloatUniform("radius", size.height * 0.5f)
                                    innerShadowShader.setFloatUniform("blur", 9.dp.toPx())
                                    innerShadowShader.setFloatUniform("alpha", if (isDark) 0.28f else 0.10f)
                                    drawRect(brush = ShaderBrush(innerShadowShader))
                                }
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = if (isDark) 0.32f else 0.85f),
                                        0.35f to Color.Transparent,
                                    ),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                    )
                }
            }
        }
    }
}
