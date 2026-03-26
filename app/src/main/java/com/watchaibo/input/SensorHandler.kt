package com.watchaibo.input

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import com.watchaibo.power.SensorPolicy
import com.watchaibo.util.WatchAiboLogger

/**
 * 센서 이벤트 콜백 인터페이스.
 * 각 센서 인식 결과를 전달받는다.
 */
interface SensorEventListener {
    /** 손목 기울기 변경 (-1~1 정규화) */
    fun onTiltChanged(tiltX: Float, tiltY: Float)

    /** 걸음 감지 */
    fun onStepDetected()

    /** 손목 올림 (시계 봄) */
    fun onWristRaise()

    /** 배터리 레벨 변경 (0~100) */
    fun onBatteryLevelChanged(level: Int)

    /** 충전 상태 변경 */
    fun onChargingStateChanged(isCharging: Boolean)
}

/**
 * Watch Aibo 센서 입력 핸들러.
 *
 * TicWatch Pro 5의 하드웨어 센서를 관리하여 눈 표현 시스템에 입력을 제공한다.
 *
 * 지원 센서:
 * - 가속도계 (TYPE_ACCELEROMETER): 손목 기울기 감지, 로우패스 필터 적용
 * - 걸음 감지기 (TYPE_STEP_DETECTOR): 걸음 이벤트 감지
 * - 손목 올림 감지: 가속도계 Z축 급격한 변화로 추정
 * - 배터리: BroadcastReceiver로 레벨 변경 감지
 *
 * 라이프사이클:
 * - [start]로 센서 등록, [stop]으로 해제
 * - Activity/Service의 onResume/onPause에서 호출할 것
 */
class SensorHandler(
    private val context: Context,
    private val listener: SensorEventListener
) {

    companion object {
        private const val TAG = "SensorHandler"

        /** 가속도계 로우패스 필터 알파값 (노이즈 제거, 0에 가까울수록 부드러움) */
        private const val LOW_PASS_ALPHA = 0.15f

        /** 중력 가속도 기준값 (m/s^2) */
        private const val GRAVITY = 9.81f

        /** 가속도계 샘플링 주기 (마이크로초) */
        private const val ACCELEROMETER_DELAY_US = SensorManager.SENSOR_DELAY_GAME

        /** 걸음 감지기 샘플링 주기 */
        private const val STEP_DETECTOR_DELAY_US = SensorManager.SENSOR_DELAY_NORMAL

        /** 손목 올림 감지용 Z축 변화 임계값 (m/s^2) */
        private const val WRIST_RAISE_Z_THRESHOLD = 4.0f

        /** 손목 올림 감지 쿨다운 시간 (ms) - 연속 감지 방지 */
        private const val WRIST_RAISE_COOLDOWN_MS = 2000L

        /** 가속도계 로깅 간격 (이벤트 수 기준, 매번 로깅하면 과도함) */
        private const val TILT_LOG_INTERVAL = 30
    }

    // ── 시스템 서비스 ──

    private val sensorManager: SensorManager? by lazy {
        try {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "SensorManager 획득 실패", e)
            null
        }
    }

    private val accelerometer: Sensor? by lazy {
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER).also {
            if (it == null) WatchAiboLogger.w(TAG, "가속도계 센서 없음")
        }
    }

    private val stepDetector: Sensor? by lazy {
        sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR).also {
            if (it == null) WatchAiboLogger.w(TAG, "걸음 감지기 센서 없음")
        }
    }

    // ── 가속도계 로우패스 필터 상태 ──

    /** 필터링된 X축 값 */
    private var filteredX: Float = 0f

    /** 필터링된 Y축 값 */
    private var filteredY: Float = 0f

    /** 이전 Z축 값 (손목 올림 감지용) */
    private var previousZ: Float = GRAVITY

    /** 로우패스 필터 초기화 여부 */
    private var isFilterInitialized: Boolean = false

    // ── 손목 올림 감지 ──

    /** 마지막 손목 올림 감지 시간 */
    private var lastWristRaiseTime: Long = 0L

    // ── 배터리 ──

    /** 마지막 보고된 배터리 레벨 (중복 콜백 방지) */
    private var lastBatteryLevel: Int = -1

    // ── 로깅 카운터 ──

    /** 가속도계 이벤트 카운터 (로깅 간격 제어용) */
    private var tiltEventCount: Int = 0

    // ── 충전 상태 ──

    /** 현재 충전 중 여부 */
    private var isCurrentlyCharging: Boolean = false

    // ── 실행 상태 ──

    /** 센서 등록 상태 */
    private var isRunning: Boolean = false

    /** 가속도계 등록 여부 */
    private var isAccelRegistered: Boolean = false

    /** 걸음 감지기 등록 여부 */
    private var isStepRegistered: Boolean = false

    // ── 센서 리스너 ──

    /**
     * 가속도계 센서 리스너.
     * X, Y 축으로 기울기를 감지하고, Z축 변화로 손목 올림을 추정한다.
     */
    private val accelerometerListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

            try {
                processAccelerometerEvent(event.values[0], event.values[1], event.values[2])
            } catch (e: Exception) {
                WatchAiboLogger.e(TAG, "가속도계 이벤트 처리 오류", e)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            WatchAiboLogger.sensor(
                "가속도계",
                "정확도 변경: $accuracy"
            )
        }
    }

    /**
     * 걸음 감지기 센서 리스너.
     * 걸음이 감지될 때마다 콜백을 호출한다.
     */
    private val stepDetectorListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_STEP_DETECTOR) return

            WatchAiboLogger.sensor("걸음감지", "걸음 감지됨")
            try {
                listener.onStepDetected()
            } catch (e: Exception) {
                WatchAiboLogger.e(TAG, "onStepDetected 콜백 오류", e)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            // 걸음 감지기는 정확도 변경 무시
        }
    }

    /**
     * 배터리 상태 변경 BroadcastReceiver.
     * 배터리 레벨이 변경될 때마다 콜백을 호출한다.
     */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return

            try {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)

                if (level < 0 || scale <= 0) {
                    WatchAiboLogger.w(TAG, "잘못된 배터리 값: level=$level, scale=$scale")
                    return
                }

                val percentage = (level * 100) / scale

                // 레벨이 실제로 변경된 경우에만 콜백 호출 (중복 방지)
                if (percentage != lastBatteryLevel) {
                    lastBatteryLevel = percentage
                    WatchAiboLogger.sensor("배터리", "레벨 변경: ${percentage}%")
                    try {
                        listener.onBatteryLevelChanged(percentage)
                    } catch (e: Exception) {
                        WatchAiboLogger.e(TAG, "onBatteryLevelChanged 콜백 오류", e)
                    }
                }

                // 충전 상태 변경 감지
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val newIsCharging = plugged != 0
                if (newIsCharging != isCurrentlyCharging) {
                    isCurrentlyCharging = newIsCharging
                    WatchAiboLogger.sensor("배터리", "충전 상태: ${if (newIsCharging) "충전 중" else "방전 중"}")
                    try {
                        listener.onChargingStateChanged(newIsCharging)
                    } catch (e: Exception) {
                        WatchAiboLogger.e(TAG, "onChargingStateChanged 콜백 오류", e)
                    }
                }
            } catch (e: Exception) {
                WatchAiboLogger.e(TAG, "배터리 상태 처리 오류", e)
            }
        }
    }

    // ── 공개 메서드 ──

    /**
     * 모든 센서를 등록하고 이벤트 수신을 시작한다.
     * Activity/Service의 onResume에서 호출할 것.
     *
     * 이미 실행 중인 경우 중복 등록을 방지한다.
     */
    fun start() {
        if (isRunning) {
            WatchAiboLogger.w(TAG, "이미 실행 중 - 중복 start() 호출 무시")
            return
        }

        WatchAiboLogger.i(TAG, "센서 핸들러 시작")
        isRunning = true

        // 가속도계 등록
        registerAccelerometer()

        // 걸음 감지기 등록
        registerStepDetector()

        // 배터리 리시버 등록
        try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(batteryReceiver, filter)
            }
            WatchAiboLogger.i(TAG, "배터리 리시버 등록 완료")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "배터리 리시버 등록 실패", e)
        }

        // 필터 상태 초기화
        resetFilterState()
    }

    /**
     * 모든 센서를 해제하고 이벤트 수신을 중지한다.
     * Activity/Service의 onPause에서 호출할 것.
     *
     * 이미 중지된 경우 안전하게 무시한다.
     */
    fun stop() {
        if (!isRunning) {
            WatchAiboLogger.w(TAG, "이미 중지됨 - 중복 stop() 호출 무시")
            return
        }

        WatchAiboLogger.i(TAG, "센서 핸들러 중지")
        isRunning = false

        // 센서 리스너 해제
        unregisterAccelerometer()
        unregisterStepDetector()

        // 배터리 리시버 해제
        try {
            context.unregisterReceiver(batteryReceiver)
            WatchAiboLogger.i(TAG, "배터리 리시버 해제 완료")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "배터리 리시버 해제 오류 (이미 해제됨?)", e)
        }

        // 필터 상태 초기화
        resetFilterState()
    }

    /**
     * 현재 센서 핸들러가 실행 중인지 반환한다.
     */
    fun isActive(): Boolean = isRunning

    /**
     * 센서 정책을 적용한다.
     * 배터리 레벨에 따라 불필요한 센서를 해제하여 전력을 절약한다.
     */
    fun applySensorPolicy(policy: SensorPolicy) {
        if (!isRunning) return

        WatchAiboLogger.i(TAG, "센서 정책 적용: $policy")

        when (policy) {
            SensorPolicy.ALL -> {
                // 모든 센서 활성 (이미 등록되지 않은 것만 등록)
                registerAccelerometer()
                registerStepDetector()
            }
            SensorPolicy.NO_STEP -> {
                // 걸음 센서만 비활성
                registerAccelerometer()
                unregisterStepDetector()
            }
            SensorPolicy.ACCEL_ONLY -> {
                // 가속도계만
                registerAccelerometer()
                unregisterStepDetector()
            }
            SensorPolicy.NONE -> {
                // 모두 비활성
                unregisterAccelerometer()
                unregisterStepDetector()
            }
        }
    }

    // ── 센서 개별 등록/해제 ──

    /**
     * 가속도계를 등록한다. 이미 등록된 경우 무시한다.
     */
    private fun registerAccelerometer() {
        if (isAccelRegistered) return

        accelerometer?.let { sensor ->
            val registered = sensorManager?.registerListener(
                accelerometerListener,
                sensor,
                ACCELEROMETER_DELAY_US
            ) ?: false

            if (registered) {
                isAccelRegistered = true
                WatchAiboLogger.i(TAG, "가속도계 등록 완료")
            } else {
                WatchAiboLogger.e(TAG, "가속도계 등록 실패")
            }
        }
    }

    /**
     * 가속도계를 해제한다. 등록되지 않은 경우 무시한다.
     */
    private fun unregisterAccelerometer() {
        if (!isAccelRegistered) return

        try {
            sensorManager?.unregisterListener(accelerometerListener)
            isAccelRegistered = false
            WatchAiboLogger.i(TAG, "가속도계 해제 완료")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "가속도계 해제 오류", e)
        }
    }

    /**
     * 걸음 감지기를 등록한다. 이미 등록된 경우 무시한다.
     */
    private fun registerStepDetector() {
        if (isStepRegistered) return

        stepDetector?.let { sensor ->
            val registered = sensorManager?.registerListener(
                stepDetectorListener,
                sensor,
                STEP_DETECTOR_DELAY_US
            ) ?: false

            if (registered) {
                isStepRegistered = true
                WatchAiboLogger.i(TAG, "걸음 감지기 등록 완료")
            } else {
                WatchAiboLogger.e(TAG, "걸음 감지기 등록 실패")
            }
        }
    }

    /**
     * 걸음 감지기를 해제한다. 등록되지 않은 경우 무시한다.
     */
    private fun unregisterStepDetector() {
        if (!isStepRegistered) return

        try {
            sensorManager?.unregisterListener(stepDetectorListener)
            isStepRegistered = false
            WatchAiboLogger.i(TAG, "걸음 감지기 해제 완료")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "걸음 감지기 해제 오류", e)
        }
    }

    // ── 내부 메서드 ──

    /**
     * 가속도계 이벤트를 처리한다.
     *
     * 1. 로우패스 필터를 적용하여 노이즈를 제거한다.
     * 2. X, Y 축 값을 -1~1로 정규화하여 기울기 콜백을 호출한다.
     * 3. Z축 변화로 손목 올림을 감지한다.
     *
     * @param rawX 가속도계 X축 원시 값 (m/s^2)
     * @param rawY 가속도계 Y축 원시 값 (m/s^2)
     * @param rawZ 가속도계 Z축 원시 값 (m/s^2)
     */
    internal fun processAccelerometerEvent(rawX: Float, rawY: Float, rawZ: Float) {
        // ── 로우패스 필터 적용 ──
        if (!isFilterInitialized) {
            // 첫 이벤트: 필터 초기값 설정
            filteredX = rawX
            filteredY = rawY
            previousZ = rawZ
            isFilterInitialized = true
            return
        }

        // 로우패스 필터: newValue = alpha * rawValue + (1 - alpha) * oldValue
        filteredX = LOW_PASS_ALPHA * rawX + (1f - LOW_PASS_ALPHA) * filteredX
        filteredY = LOW_PASS_ALPHA * rawY + (1f - LOW_PASS_ALPHA) * filteredY

        // ── 기울기 정규화 (-1 ~ 1) ──
        // 중력 기준으로 정규화 (약 9.81 m/s^2가 최대)
        val normalizedTiltX = (filteredX / GRAVITY).coerceIn(-1f, 1f)
        val normalizedTiltY = (filteredY / GRAVITY).coerceIn(-1f, 1f)

        // 주기적 로깅 (매 이벤트마다 하면 과도)
        tiltEventCount++
        if (tiltEventCount % TILT_LOG_INTERVAL == 0) {
            WatchAiboLogger.sensor(
                "기울기",
                "X=${"%.2f".format(normalizedTiltX)}, Y=${"%.2f".format(normalizedTiltY)} " +
                    "(원시: X=${"%.1f".format(rawX)}, Y=${"%.1f".format(rawY)})"
            )
        }

        // 기울기 콜백 호출
        try {
            listener.onTiltChanged(normalizedTiltX, normalizedTiltY)
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "onTiltChanged 콜백 오류", e)
        }

        // ── 손목 올림 감지 ──
        detectWristRaise(rawZ)

        // 이전 Z축 값 업데이트
        previousZ = rawZ
    }

    /**
     * Z축 변화로 손목 올림을 감지한다.
     * Z축이 급격히 증가하면 (시계를 보기 위해 손목을 올림) 손목 올림으로 판정한다.
     *
     * @param currentZ 현재 Z축 값 (m/s^2)
     */
    private fun detectWristRaise(currentZ: Float) {
        val zDelta = currentZ - previousZ
        val now = System.currentTimeMillis()

        // Z축이 임계값 이상 급격히 증가하고, 쿨다운 시간이 지났으면 손목 올림
        if (zDelta > WRIST_RAISE_Z_THRESHOLD && (now - lastWristRaiseTime) > WRIST_RAISE_COOLDOWN_MS) {
            lastWristRaiseTime = now
            WatchAiboLogger.sensor(
                "손목올림",
                "Z축 변화=${"%.2f".format(zDelta)} (임계값=$WRIST_RAISE_Z_THRESHOLD)"
            )
            try {
                listener.onWristRaise()
            } catch (e: Exception) {
                WatchAiboLogger.e(TAG, "onWristRaise 콜백 오류", e)
            }
        }
    }

    /**
     * 로우패스 필터 및 내부 상태를 초기화한다.
     */
    private fun resetFilterState() {
        filteredX = 0f
        filteredY = 0f
        previousZ = GRAVITY
        isFilterInitialized = false
        lastWristRaiseTime = 0L
        lastBatteryLevel = -1
        tiltEventCount = 0
        isCurrentlyCharging = false
        WatchAiboLogger.d(TAG, "필터 상태 초기화")
    }
}

/**
 * Compose Modifier 확장 함수.
 * Watch Aibo 크라운(로터리) 입력을 처리한다.
 *
 * TicWatch Pro 5의 물리적 크라운 회전을 감지하여 콜백을 호출한다.
 * - 양수: 시계 방향 회전
 * - 음수: 반시계 방향 회전
 *
 * @param onRotation 회전값을 전달받는 콜백 (양수=시계방향, 음수=반시계방향)
 * @return 크라운 입력이 연결된 Modifier
 */
fun Modifier.watchAiboCrownInput(onRotation: (Float) -> Unit): Modifier {
    return this.onRotaryScrollEvent { event ->
        val scrollPixels = event.verticalScrollPixels

        // 0이 아닌 유효한 회전만 처리
        if (scrollPixels != 0f) {
            WatchAiboLogger.sensor(
                "크라운",
                "회전: ${"%.2f".format(scrollPixels)} " +
                    "(${if (scrollPixels > 0f) "시계방향" else "반시계방향"})"
            )
            try {
                onRotation(scrollPixels)
            } catch (e: Exception) {
                WatchAiboLogger.e("SensorHandler", "onRotation 콜백 오류", e)
            }
        }

        // 이벤트 소비 (다른 핸들러로 전파 방지)
        true
    }
}
