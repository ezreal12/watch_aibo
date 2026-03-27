package com.watchaibo.input

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.watchaibo.util.WatchAiboLogger

/**
 * 터치 이벤트 콜백 인터페이스.
 * 각 제스처 인식 결과를 전달받는다.
 */
interface TouchEventListener {
    /** 단일 탭 - 화면 좌표 (정규화 -1~1) */
    fun onTap(x: Float, y: Float)

    /** 더블탭 -> 하트 눈 */
    fun onDoubleTap()

    /** 쓰다듬기 -> 행복 */
    fun onPetting()

    /** 빠른 연속 탭 (3회+) -> 어지러움 */
    fun onRapidTaps(count: Int)

    /** 드래그 시선 추적 - 화면 좌표 (정규화 -1~1) */
    fun onDragGaze(x: Float, y: Float)
}

/**
 * Watch Aibo 터치 제스처 인식 핸들러.
 *
 * 원형 스마트워치(TicWatch Pro 5) 화면에서 다양한 터치 제스처를 인식하여
 * [TouchEventListener]를 통해 콜백을 전달한다.
 *
 * 지원 제스처:
 * - 탭: 화면 좌표를 -1~1로 정규화하여 전달
 * - 더블탭: 하트 눈 트리거
 * - 쓰다듬기: 눈 위에서 드래그 (3회+ 이동)
 * - 연속 빠른 탭: 500ms 이내 3회 이상 탭
 * - 드래그 시선 추적: 눈 밖에서 드래그 시 시선이 따라감
 */
class TouchHandler(
    internal val listener: TouchEventListener,
    internal val isPointOnEye: ((Float, Float) -> Boolean)? = null
) {

    companion object {
        private const val TAG = "TouchHandler"

        /** 연속 빠른 탭 판정 시간 윈도우 (ms) */
        private const val RAPID_TAP_WINDOW_MS = 500L

        /** 연속 빠른 탭 최소 횟수 */
        private const val RAPID_TAP_MIN_COUNT = 3

        /** TicWatch Pro 5 화면 크기 기준 (픽셀, 454x454 원형) */
        private const val SCREEN_SIZE_PX = 454f

        /** 화면 중심 좌표 */
        private const val SCREEN_CENTER = SCREEN_SIZE_PX / 2f
    }

    // ── 연속 빠른 탭 추적 ──

    /** 최근 탭 타임스탬프 리스트 */
    private val recentTapTimestamps = mutableListOf<Long>()

    /**
     * 화면 좌표를 -1~1 범위로 정규화한다.
     * 화면 중심이 (0, 0), 가장자리가 -1 또는 1이 된다.
     *
     * @param x 화면 X 좌표 (픽셀)
     * @param y 화면 Y 좌표 (픽셀)
     * @return 정규화된 좌표 Pair(normalizedX, normalizedY)
     */
    internal fun normalizeCoordinates(x: Float, y: Float): Pair<Float, Float> {
        val normalizedX = ((x - SCREEN_CENTER) / SCREEN_CENTER).coerceIn(-1f, 1f)
        val normalizedY = ((y - SCREEN_CENTER) / SCREEN_CENTER).coerceIn(-1f, 1f)
        return normalizedX to normalizedY
    }

    /**
     * 탭 이벤트를 처리한다.
     * 연속 빠른 탭 감지도 동시에 수행한다.
     *
     * @param offset 탭 위치 (화면 좌표)
     */
    internal fun handleTap(offset: Offset) {
        val now = System.currentTimeMillis()
        val (normalizedX, normalizedY) = normalizeCoordinates(offset.x, offset.y)

        WatchAiboLogger.touch(
            "탭",
            "원본=(${offset.x}, ${offset.y}), 정규화=($normalizedX, $normalizedY)"
        )

        // 연속 빠른 탭 추적
        recentTapTimestamps.add(now)
        // 윈도우 밖의 오래된 타임스탬프 제거
        recentTapTimestamps.removeAll { now - it > RAPID_TAP_WINDOW_MS }

        if (recentTapTimestamps.size >= RAPID_TAP_MIN_COUNT) {
            val count = recentTapTimestamps.size
            WatchAiboLogger.touch("연속빠른탭", "감지: ${count}회 (${RAPID_TAP_WINDOW_MS}ms 이내)")
            try {
                listener.onRapidTaps(count)
            } catch (e: Exception) {
                WatchAiboLogger.e(TAG, "onRapidTaps 콜백 오류", e)
            }
            recentTapTimestamps.clear()
            return
        }

        // 일반 탭 콜백
        try {
            listener.onTap(normalizedX, normalizedY)
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "onTap 콜백 오류", e)
        }
    }

    /**
     * 더블탭 이벤트를 처리한다.
     */
    internal fun handleDoubleTap() {
        WatchAiboLogger.touch("더블탭", "하트 눈 트리거")
        // 더블탭이 발생하면 연속 탭 카운터 리셋
        recentTapTimestamps.clear()
        try {
            listener.onDoubleTap()
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "onDoubleTap 콜백 오류", e)
        }
    }

    /**
     * 내부 상태를 초기화한다.
     * 화면 전환 등의 시점에 호출할 수 있다.
     */
    fun reset() {
        recentTapTimestamps.clear()
        WatchAiboLogger.d(TAG, "터치 핸들러 상태 초기화")
    }
}

/**
 * Compose Modifier 확장 함수.
 * Watch Aibo 터치 입력을 처리하는 pointerInput을 추가한다.
 *
 * 탭 계열 제스처(탭, 더블탭)는 detectTapGestures로 처리하고,
 * 드래그 제스처는 detectDragGestures로 처리한다.
 * - 눈 위 드래그: 쓰다듬기 (onPetting)
 * - 눈 밖 드래그: 시선 추적 (onDragGaze)
 *
 * @param handler 터치 이벤트를 처리할 [TouchHandler] 인스턴스
 * @return 터치 입력이 연결된 Modifier
 */
fun Modifier.watchAiboTouchInput(handler: TouchHandler): Modifier {
    return this
        // ── 탭 계열 제스처 감지 (detectTapGestures) ──
        .pointerInput(handler) {
            detectTapGestures(
                onTap = { offset ->
                    handler.handleTap(offset)
                },
                onDoubleTap = { _ ->
                    handler.handleDoubleTap()
                }
            )
        }
        // ── 드래그 제스처 감지: 쓰다듬기 / 시선 추적 ──
        .pointerInput(handler) {
            var isDragOnEye = false
            var dragMoveCount = 0

            detectDragGestures(
                onDragStart = { startOffset ->
                    // 드래그 시작점이 눈 위인지 판정
                    isDragOnEye = handler.isPointOnEye?.invoke(
                        startOffset.x, startOffset.y
                    ) ?: false
                    dragMoveCount = 0
                    WatchAiboLogger.d("TouchInput", "드래그 시작: 눈 위=$isDragOnEye")
                },
                onDrag = { change, _ ->
                    change.consume()
                    dragMoveCount++
                    if (!isDragOnEye) {
                        // 눈 밖 드래그 → 시선 추적
                        val (normX, normY) = handler.normalizeCoordinates(
                            change.position.x, change.position.y
                        )
                        try {
                            handler.listener.onDragGaze(normX, normY)
                        } catch (e: Exception) {
                            WatchAiboLogger.e("TouchInput", "onDragGaze 콜백 오류", e)
                        }
                    }
                },
                onDragEnd = {
                    if (isDragOnEye && dragMoveCount >= 3) {
                        // 눈 위에서 3회+ 이동 → 쓰다듬기
                        WatchAiboLogger.touch(
                            "쓰다듬기",
                            "눈 위 드래그 (${dragMoveCount}회 이동)"
                        )
                        try {
                            handler.listener.onPetting()
                        } catch (e: Exception) {
                            WatchAiboLogger.e("TouchInput", "onPetting 콜백 오류", e)
                        }
                    }
                    isDragOnEye = false
                    dragMoveCount = 0
                },
                onDragCancel = {
                    isDragOnEye = false
                    dragMoveCount = 0
                }
            )
        }
}
