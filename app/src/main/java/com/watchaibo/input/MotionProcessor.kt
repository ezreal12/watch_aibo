package com.watchaibo.input

import com.watchaibo.util.WatchAiboLogger
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * 가속도계 + 자이로스코프 상보필터 및 모션 제스처 감지.
 * SensorHandler에서 원시 센서 데이터를 받아 처리한다.
 */
class MotionProcessor {

    companion object {
        private const val TAG = "MotionProc"

        /** 상보필터 알파: 가속도계 비율 (0.02 = 2% 가속도계 + 98% 자이로) */
        private const val COMPLEMENTARY_ALPHA = 0.02f

        /** 중력 가속도 (m/s²) */
        private const val GRAVITY = 9.81f

        /** 흔들림 감지 임계값 (m/s², 3축 합성) */
        private const val SHAKE_THRESHOLD = 12f

        /** 급회전 감지 임계값 (rad/s) */
        private const val QUICK_ROTATION_THRESHOLD = 2f

        /** 제스처 쿨다운 (ms) */
        private const val GESTURE_COOLDOWN_MS = 1000L
    }

    // ── 상보필터 상태 ──
    private var filteredPitch: Float = 0f
    private var filteredRoll: Float = 0f
    private var lastGyroTimestampNs: Long = 0L
    private var hasGyro: Boolean = false

    // ── 제스처 감지 ──
    private var lastShakeTimeMs: Long = 0L
    private var lastRotationTimeMs: Long = 0L

    /** 상보필터 결과: 틸트 X (-1~1) */
    var tiltX: Float = 0f
        private set
    /** 상보필터 결과: 틸트 Y (-1~1) */
    var tiltY: Float = 0f
        private set

    /**
     * 가속도계 데이터 처리.
     * 자이로가 없으면 가속도계 단독으로 틸트 계산.
     */
    fun processAccelerometer(x: Float, y: Float, z: Float) {
        // 가속도계에서 틸트 각도 계산 (라디안)
        val accelPitch = atan2(y, sqrt(x * x + z * z))
        val accelRoll = atan2(-x, z)

        if (!hasGyro) {
            // 자이로 없으면 가속도계 단독 (로우패스 필터)
            tiltX = (accelRoll / (Math.PI / 2).toFloat()).coerceIn(-1f, 1f)
            tiltY = (accelPitch / (Math.PI / 2).toFloat()).coerceIn(-1f, 1f)
        } else {
            // 상보필터: 가속도계 부분 (2%)
            filteredPitch = COMPLEMENTARY_ALPHA * accelPitch + (1 - COMPLEMENTARY_ALPHA) * filteredPitch
            filteredRoll = COMPLEMENTARY_ALPHA * accelRoll + (1 - COMPLEMENTARY_ALPHA) * filteredRoll
            tiltX = (filteredRoll / (Math.PI / 2).toFloat()).coerceIn(-1f, 1f)
            tiltY = (filteredPitch / (Math.PI / 2).toFloat()).coerceIn(-1f, 1f)
        }
    }

    /**
     * 자이로스코프 데이터 처리.
     * 상보필터의 자이로 부분 (98%) 업데이트.
     */
    fun processGyroscope(x: Float, y: Float, z: Float, timestampNs: Long) {
        hasGyro = true
        if (lastGyroTimestampNs == 0L) {
            lastGyroTimestampNs = timestampNs
            return
        }

        val dt = (timestampNs - lastGyroTimestampNs) / 1_000_000_000f // ns → s
        lastGyroTimestampNs = timestampNs

        if (dt > 0f && dt < 1f) {
            // 자이로 적분
            filteredPitch += x * dt
            filteredRoll += y * dt
        }
    }

    /**
     * 흔들림 감지. 3축 합성 가속도가 임계값 초과 시 true.
     */
    fun detectShake(x: Float, y: Float, z: Float, currentTimeMs: Long): Boolean {
        val magnitude = sqrt(x * x + y * y + z * z)
        if (magnitude > SHAKE_THRESHOLD && (currentTimeMs - lastShakeTimeMs) > GESTURE_COOLDOWN_MS) {
            lastShakeTimeMs = currentTimeMs
            WatchAiboLogger.sensor("Shake", "흔들림 감지: magnitude=%.1f".format(magnitude))
            return true
        }
        return false
    }

    /**
     * 급회전 감지. 자이로 각속도가 임계값 초과 시 true.
     */
    fun detectQuickRotation(x: Float, y: Float, z: Float, currentTimeMs: Long): Boolean {
        val angularVelocity = sqrt(x * x + y * y + z * z)
        if (angularVelocity > QUICK_ROTATION_THRESHOLD && (currentTimeMs - lastRotationTimeMs) > GESTURE_COOLDOWN_MS) {
            lastRotationTimeMs = currentTimeMs
            WatchAiboLogger.sensor("Rotation", "급회전 감지: angular=%.1f rad/s".format(angularVelocity))
            return true
        }
        return false
    }
}
