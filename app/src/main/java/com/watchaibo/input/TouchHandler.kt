package com.watchaibo.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.watchaibo.util.WatchAiboLogger
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 터치 이벤트 콜백 인터페이스.
 * 각 제스처 인식 결과를 전달받는다.
 */
interface TouchEventListener {
    /** 단일 탭 - 화면 좌표 (정규화 -1~1) */
    fun onTap(x: Float, y: Float)

    /** 더블탭 -> 하트 눈 */
    fun onDoubleTap()

    /** 롱프레스 -> 졸림 */
    fun onLongPress()

    /** 쓰다듬기 -> 행복 */
    fun onPetting()

    /** 빠른 연속 탭 (3회+) -> 어지러움 */
    fun onRapidTaps(count: Int)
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
 * - 롱프레스: 졸림 트리거
 * - 쓰다듬기: 짧은 거리 터치 3회 이상 (1초 이내)
 * - 연속 빠른 탭: 500ms 이내 3회 이상 탭
 * - 스와이프 패스스루: 긴 거리 스와이프는 소비하지 않음
 */
class TouchHandler(private val listener: TouchEventListener) {

    companion object {
        private const val TAG = "TouchHandler"

        /** 연속 빠른 탭 판정 시간 윈도우 (ms) */
        private const val RAPID_TAP_WINDOW_MS = 500L

        /** 연속 빠른 탭 최소 횟수 */
        private const val RAPID_TAP_MIN_COUNT = 3

        /** 쓰다듬기 판정 시간 윈도우 (ms) */
        private const val PETTING_WINDOW_MS = 1000L

        /** 쓰다듬기 판정 최소 터치 횟수 */
        private const val PETTING_MIN_TOUCHES = 3

        /** 쓰다듬기 최대 이동 거리 (dp 기준, 픽셀로 변환 필요) */
        private const val PETTING_MAX_DISTANCE_DP = 30f

        /** 스와이프로 간주하는 최소 거리 (dp 기준) */
        private const val SWIPE_MIN_DISTANCE_DP = 50f

        /** TicWatch Pro 5 화면 크기 기준 (픽셀, 454x454 원형) */
        private const val SCREEN_SIZE_PX = 454f

        /** 화면 중심 좌표 */
        private const val SCREEN_CENTER = SCREEN_SIZE_PX / 2f
    }

    // ── 연속 빠른 탭 추적 ──

    /** 최근 탭 타임스탬프 리스트 */
    private val recentTapTimestamps = mutableListOf<Long>()

    // ── 쓰다듬기 추적 ──

    /** 최근 짧은 터치 이벤트 타임스탬프 리스트 */
    private val recentShortTouches = mutableListOf<Long>()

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
     * 롱프레스 이벤트를 처리한다.
     */
    internal fun handleLongPress() {
        WatchAiboLogger.touch("롱프레스", "졸림 트리거")
        // 롱프레스가 발생하면 연속 탭 카운터 리셋
        recentTapTimestamps.clear()
        try {
            listener.onLongPress()
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "onLongPress 콜백 오류", e)
        }
    }

    /**
     * 짧은 터치 이동(쓰다듬기 후보)을 기록한다.
     * 1초 이내에 3회 이상 짧은 거리 터치가 감지되면 쓰다듬기로 인식한다.
     *
     * @param distance 터치 이동 거리 (픽셀)
     * @param density 현재 디스플레이 밀도 (dp -> px 변환용)
     */
    internal fun recordShortTouch(distance: Float, density: Float) {
        val distanceDp = distance / density
        if (distanceDp > PETTING_MAX_DISTANCE_DP) {
            // 이동 거리가 너무 길면 쓰다듬기가 아님
            return
        }

        val now = System.currentTimeMillis()
        recentShortTouches.add(now)
        // 윈도우 밖의 오래된 타임스탬프 제거
        recentShortTouches.removeAll { now - it > PETTING_WINDOW_MS }

        WatchAiboLogger.touch(
            "짧은터치",
            "거리=${distanceDp}dp, 최근횟수=${recentShortTouches.size}"
        )

        if (recentShortTouches.size >= PETTING_MIN_TOUCHES) {
            WatchAiboLogger.touch("쓰다듬기", "감지: ${recentShortTouches.size}회 터치")
            try {
                listener.onPetting()
            } catch (e: Exception) {
                WatchAiboLogger.e(TAG, "onPetting 콜백 오류", e)
            }
            recentShortTouches.clear()
        }
    }

    /**
     * 두 점 사이의 유클리드 거리를 계산한다.
     */
    internal fun calculateDistance(start: Offset, end: Offset): Float {
        val dx = end.x - start.x
        val dy = end.y - start.y
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * 내부 상태를 초기화한다.
     * 화면 전환 등의 시점에 호출할 수 있다.
     */
    fun reset() {
        recentTapTimestamps.clear()
        recentShortTouches.clear()
        WatchAiboLogger.d(TAG, "터치 핸들러 상태 초기화")
    }
}

/**
 * Compose Modifier 확장 함수.
 * Watch Aibo 터치 입력을 처리하는 pointerInput을 추가한다.
 *
 * 탭 계열 제스처(탭, 더블탭, 롱프레스)만 이벤트를 소비하며,
 * 스와이프는 부모 레이아웃으로 전달하여 시스템 기본 동작을 유지한다.
 *
 * 또한 쓰다듬기(짧은 거리 드래그 반복) 감지를 위한 별도의 포인터 입력도 처리한다.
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
                },
                onLongPress = { _ ->
                    handler.handleLongPress()
                }
            )
        }
        // ── 쓰다듬기 및 스와이프 패스스루 감지 ──
        .pointerInput(handler) {
            val swipeMinDistancePx = SWIPE_MIN_DISTANCE_DP_CONST * density

            awaitEachGesture {
                // 첫 번째 다운 이벤트 대기
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                val startPosition = down.position

                // 업 이벤트 또는 취소 대기
                val up = waitForUpOrCancellation()

                if (up != null) {
                    val endPosition = up.position
                    val distance = handler.calculateDistance(startPosition, endPosition)

                    if (distance > swipeMinDistancePx) {
                        // 긴 거리 스와이프: 이벤트를 소비하지 않음 (시스템에 전달)
                        WatchAiboLogger.touch(
                            "스와이프패스스루",
                            "거리=${distance / density}dp - 시스템 전달"
                        )
                    } else if (distance > 0f) {
                        // 짧은 거리 이동: 쓰다듬기 후보로 기록
                        handler.recordShortTouch(distance, density)
                    }
                }
            }
        }
}

/**
 * 스와이프 최소 거리 상수 (dp).
 * Modifier 확장 함수 내에서 companion object에 접근하기 어려우므로 패키지 레벨 상수로 선언.
 */
private const val SWIPE_MIN_DISTANCE_DP_CONST = 50f
