package com.watchaibo.engine

import com.watchaibo.util.WatchAiboLogger
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/** REPLACE: 최고 priority 레이어가 base, ADDITIVE: base 위에 합산 */
enum class GazeBlendMode { REPLACE, ADDITIVE }

/** 개별 시선 레이어. 독립적으로 목표를 추적하며, weight에 따라 합성에 참여한다. */
class GazeLayerController(
    private val lerpSpeed: Float,
    val blendMode: GazeBlendMode,
    val priority: Int
) {
    var currentX: Float = 0f; private set
    var currentY: Float = 0f; private set
    var weight: Float = 0f

    private var targetX: Float = 0f
    private var targetY: Float = 0f

    fun setTarget(x: Float, y: Float) {
        targetX = x
        targetY = y
    }

    /** 프레임 독립적 LERP 보간. weight가 0이면 스킵. */
    fun update(deltaTimeMs: Long, speedMultiplier: Float) {
        if (weight <= 0f) return
        val t = (lerpSpeed * speedMultiplier * (deltaTimeMs / 16.667f)).coerceIn(0f, 1f)
        currentX += (targetX - currentX) * t
        currentY += (targetY - currentY) * t
    }

    /** 현재 위치가 목표에 충분히 가까운지 판정 */
    fun hasArrived(): Boolean {
        val dx = abs(currentX - targetX)
        val dy = abs(currentY - targetY)
        return sqrt(dx * dx + dy * dy) < ARRIVAL_THRESHOLD
    }

    /** 즉시 리셋 (weight=0, 위치=0) */
    fun reset() {
        weight = 0f
        currentX = 0f
        currentY = 0f
        targetX = 0f
        targetY = 0f
    }

    companion object {
        private const val ARRIVAL_THRESHOLD = 0.005f
    }
}

/**
 * 다중 레이어를 합성하여 최종 시선 좌표를 생성하는 컴포지터.
 * 레이어: idleGaze(REPLACE,p0), tiltOffset(ADDITIVE,p0), tapTarget(REPLACE,p5), touchDrag(REPLACE,p10), musicSway(ADDITIVE,p0)
 * 합성: 최고 priority REPLACE가 base → ADDITIVE 합산 → clamp(-1,1)
 */
class GazeCompositor {
    companion object {
        private const val TAG = "GazeComp"
        private const val RANDOM_X_RANGE = 0.7f
        private const val RANDOM_Y_RANGE = 0.3f
        private const val IDLE_MIN_INTERVAL_MS = 1500L
        private const val IDLE_MAX_INTERVAL_MS = 4000L
        private const val TAP_DECAY_DURATION_MS = 2000f
        private const val MAX_DELTA_TIME_MS = 100L
    }

    val idleGaze = GazeLayerController(lerpSpeed = 0.06f, blendMode = GazeBlendMode.REPLACE, priority = 0)
    val tiltOffset = GazeLayerController(lerpSpeed = 0.15f, blendMode = GazeBlendMode.ADDITIVE, priority = 0)
    val tapTarget = GazeLayerController(lerpSpeed = 0.12f, blendMode = GazeBlendMode.REPLACE, priority = 5)
    val touchDrag = GazeLayerController(lerpSpeed = 0.25f, blendMode = GazeBlendMode.REPLACE, priority = 10)
    val musicSway = GazeLayerController(lerpSpeed = 0.20f, blendMode = GazeBlendMode.ADDITIVE, priority = 0)

    private val allLayers = listOf(idleGaze, tiltOffset, tapTarget, touchDrag, musicSway)

    /** priority 내림차순으로 정렬된 레이어 캐시 (priority는 고정값이므로 한 번만 정렬) */
    private val layersByPriorityDesc = allLayers.sortedByDescending { it.priority }

    private var speedMultiplier: Float = 1.0f
    private var accumulatedTimeMs: Long = 0L
    private var nextIdleLookTimeMs: Long = 0L
    private var tapWeightDecayRate: Float = 1f / TAP_DECAY_DURATION_MS
    private var initialized: Boolean = false

    init {
        idleGaze.weight = 1.0f
        tiltOffset.weight = 1.0f
    }

    /** 매 프레임 호출. 합성된 최종 시선 좌표 (x, y) 각각 -1.0~1.0 반환. */
    fun composite(deltaTimeMs: Long): Pair<Float, Float> {
        if (!initialized) {
            initialized = true
            scheduleNextIdleLook()
            WatchAiboLogger.i(TAG, "초기화 완료 - speedMultiplier: $speedMultiplier")
        }

        val clamped = deltaTimeMs.coerceIn(0L, MAX_DELTA_TIME_MS)
        accumulatedTimeMs += clamped

        // 1) Idle 타이머 처리
        updateIdleTimer()

        // 2) tapTarget weight 감쇠
        if (tapTarget.weight > 0f) {
            tapTarget.weight = (tapTarget.weight - tapWeightDecayRate * clamped).coerceAtLeast(0f)
        }

        // 3) 모든 레이어 독립 업데이트
        for (layer in allLayers) {
            layer.update(clamped, speedMultiplier)
        }

        // 4) 합성: 최고 priority REPLACE 레이어가 base (캐싱된 정렬 사용)
        var baseX = 0f
        var baseY = 0f
        var baseFound = false
        for (layer in layersByPriorityDesc) {
            if (layer.blendMode == GazeBlendMode.REPLACE && layer.weight > 0f) {
                baseX = layer.currentX * layer.weight
                baseY = layer.currentY * layer.weight
                baseFound = true
                break
            }
        }
        if (!baseFound) {
            baseX = idleGaze.currentX
            baseY = idleGaze.currentY
        }

        // 5) ADDITIVE 레이어 합산
        var addX = 0f
        var addY = 0f
        for (layer in allLayers) {
            if (layer.blendMode == GazeBlendMode.ADDITIVE && layer.weight > 0f) {
                addX += layer.currentX * layer.weight
                addY += layer.currentY * layer.weight
            }
        }

        // 6) 클램프
        val finalX = (baseX + addX).coerceIn(-1f, 1f)
        val finalY = (baseY + addY).coerceIn(-1f, 1f)
        return Pair(finalX, finalY)
    }

    /** 속도 배율 설정. Idle 간격과 LERP 속도 모두에 적용된다. */
    fun setSpeed(multiplier: Float) {
        val clamped = multiplier.coerceIn(0.1f, 5.0f)
        if (clamped == speedMultiplier) return
        WatchAiboLogger.i(TAG, "속도 변경: $speedMultiplier -> $clamped")
        speedMultiplier = clamped
    }

    /** idleGaze 레이어가 현재 목표에 도달했는지 반환. */
    fun hasArrived(): Boolean = idleGaze.hasArrived()

    // --- Idle 내부 로직 ---

    private fun updateIdleTimer() {
        if (accumulatedTimeMs >= nextIdleLookTimeMs) {
            performIdleRandomLook()
            scheduleNextIdleLook()
        }
    }

    private fun performIdleRandomLook() {
        val rx = Random.nextFloat() * 2 * RANDOM_X_RANGE - RANDOM_X_RANGE
        val ry = Random.nextFloat() * 2 * RANDOM_Y_RANGE - RANDOM_Y_RANGE
        idleGaze.setTarget(rx, ry)
        WatchAiboLogger.d(TAG, "Idle 랜덤 시선: (%.2f, %.2f)".format(rx, ry))
    }

    private fun scheduleNextIdleLook() {
        val adjMin = (IDLE_MIN_INTERVAL_MS / speedMultiplier).toLong().coerceAtLeast(300L)
        val adjMax = (IDLE_MAX_INTERVAL_MS / speedMultiplier).toLong().coerceAtLeast(adjMin + 300L)
        val interval = Random.nextLong(adjMin, adjMax + 1)
        nextIdleLookTimeMs = accumulatedTimeMs + interval
        WatchAiboLogger.d(TAG, "다음 Idle 시선: +${interval}ms (범위: ${adjMin}~${adjMax}ms)")
    }
}
