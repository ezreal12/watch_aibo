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
import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import com.watchaibo.power.SensorPolicy
import com.watchaibo.util.WatchAiboLogger
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    /** 심박수 변경 (bpm, 정확도) */
    fun onHeartRateChanged(bpm: Float, accuracy: Int)

    /** 착용 상태 변경 (true=착용 중, false=벗음) */
    fun onWearingStateChanged(isWearing: Boolean)

    /** 흔들림(Shake) 감지 */
    fun onShakeDetected()

    /** 급회전 감지 */
    fun onQuickRotationDetected()
}

/**
 * Watch Aibo 센서 입력 핸들러.
 *
 * TicWatch Pro 5의 하드웨어 센서를 관리하여 눈 표현 시스템에 입력을 제공한다.
 *
 * 지원 센서:
 * - 가속도계 (TYPE_ACCELEROMETER): 손목 기울기 감지, 상보필터(MotionProcessor) 적용
 * - 자이로스코프 (TYPE_GYROSCOPE): 상보필터 + 급회전 감지
 * - 걸음 감지기 (TYPE_STEP_DETECTOR): 걸음 이벤트 감지
 * - 심박수 (TYPE_HEART_RATE): 실시간 심박 측정
 * - Off-Body (TYPE_LOW_LATENCY_OFFBODY_DETECT): 착용 상태 감지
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
        private const val ACCELEROMETER_DELAY_US = SensorManager.SENSOR_DELAY_UI  // ~60ms, 16Hz

        /** 자이로스코프 샘플링 주기 (마이크로초) */
        private const val GYROSCOPE_DELAY_US = 100_000  // 100ms, 10Hz

        /** 걸음 감지기 샘플링 주기 */
        private const val STEP_DETECTOR_DELAY_US = SensorManager.SENSOR_DELAY_NORMAL

        /** 손목 올림 감지용 Z축 변화 임계값 (m/s^2) */
        private const val WRIST_RAISE_Z_THRESHOLD = 4.0f

        /** 손목 올림 감지 쿨다운 시간 (ms) - 연속 감지 방지 */
        private const val WRIST_RAISE_COOLDOWN_MS = 2000L

        /** 가속도계 로깅 간격 (이벤트 수 기준, 매번 로깅하면 과도함) */
        private const val TILT_LOG_INTERVAL = 100

        /** onTiltChanged 콜백 최소 간격 (ms) - 프레임 레이트(30fps) 이상 호출 방지 */
        private const val TILT_CALLBACK_INTERVAL_MS = 33L

        /** 심박수 주기적 샘플링: 측정 시간 (30초) */
        private const val HR_MEASURE_DURATION_MS = 30_000L

        /** 심박수 주기적 샘플링: 휴식 시간 (5분) */
        private const val HR_REST_DURATION_MS = 300_000L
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

    private val gyroSensor: Sensor? by lazy {
        sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE).also {
            if (it == null) WatchAiboLogger.w(TAG, "자이로스코프 센서 없음")
        }
    }

    private val heartRateSensor: Sensor? by lazy {
        sensorManager?.getDefaultSensor(Sensor.TYPE_HEART_RATE).also {
            if (it == null) WatchAiboLogger.w(TAG, "심박수 센서 없음")
        }
    }

    private val offBodySensor: Sensor? by lazy {
        sensorManager?.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT).also {
            if (it == null) WatchAiboLogger.w(TAG, "Off-Body 센서 없음 - 가속도계 기반 착용 추정 사용")
        }
    }

    // ── 모션 프로세서 (상보필터 + 제스처 감지) ──
    private val motionProcessor = MotionProcessor()

    // ── 내부 상태 ──
    private var filteredX: Float = 0f
    private var filteredY: Float = 0f
    private var previousZ: Float = GRAVITY
    private var isFilterInitialized: Boolean = false
    private var lastWristRaiseTime: Long = 0L
    private var lastBatteryLevel: Int = -1
    private var tiltEventCount: Int = 0
    private var isCurrentlyCharging: Boolean = false
    private var lastTiltCallbackTimeMs: Long = 0L

    // ── 3센서 융합 착용 판정 (Off-Body + AccelIdle + HR) ──
    private val accelMagnitudeBuffer = FloatArray(60)
    private var accelBufferIndex = 0
    private var accelBufferFilled = false
    private var lastAccelSampleTimeMs = 0L
    private var currentMagnitudeSum = 0f
    private var currentMagnitudeCount = 0
    private var isAccelIdle = false
    private val ACCEL_IDLE_VARIANCE_THRESHOLD = 1.0f   // 착용 판정 전용 (표정 무관)
    private val ACCEL_SAMPLE_INTERVAL_MS = 1000L

    private var offBodyWearing = true              // Off-Body IR 센서 최신 값
    private var hrDetected = false                 // 심박수 감지 여부 (bpm > 0)
    private var lastHrTimeMs = 0L                  // 마지막 HR 감지 시각
    private val HR_TIMEOUT_MS = 30_000L            // HR 30초 미수신 시 미감지로 전환

    private var fusedWearing = true                // 융합 판정 결과
    private var notWearingSinceMs = 0L             // "미착용" 연속 시작 시각 (0=착용 중)
    private val WEARING_HYSTERESIS_MS = 30_000L    // 미착용 30초 유지 후 블랙스크린

    // ── 심박수 주기적 샘플링 ──
    private val hrCoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var hrPeriodicJob: Job? = null
    private var lastValidHeartRate: Float = 0f

    // ── 실행/등록 상태 ──
    private var isRunning: Boolean = false
    private var isAccelRegistered: Boolean = false
    private var isStepRegistered: Boolean = false
    private var isGyroRegistered: Boolean = false
    private var isHeartRateRegistered: Boolean = false
    private var isOffBodyRegistered: Boolean = false

    // ── 센서 리스너 ──

    /** 가속도계: 기울기 + 손목올림 + 흔들림 감지 */
    private val accelerometerListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
            try {
                processAccelerometerEvent(event.values[0], event.values[1], event.values[2])
            } catch (e: Exception) { WatchAiboLogger.e(TAG, "가속도계 이벤트 처리 오류", e) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            WatchAiboLogger.sensor("가속도계", "정확도 변경: $accuracy")
        }
    }

    /** 걸음 감지기 */
    private val stepDetectorListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_STEP_DETECTOR) return
            WatchAiboLogger.sensor("걸음감지", "걸음 감지됨")
            try { listener.onStepDetected() }
            catch (e: Exception) { WatchAiboLogger.e(TAG, "onStepDetected 콜백 오류", e) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    /** 자이로스코프: 상보필터 업데이트 + 급회전 감지 */
    private val gyroListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_GYROSCOPE) return
            try {
                val v = event.values
                motionProcessor.processGyroscope(v[0], v[1], v[2], event.timestamp)
                if (motionProcessor.detectQuickRotation(v[0], v[1], v[2], SystemClock.uptimeMillis())) {
                    listener.onQuickRotationDetected()
                }
            } catch (e: Exception) { WatchAiboLogger.e(TAG, "자이로스코프 이벤트 처리 오류", e) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            WatchAiboLogger.sensor("자이로", "정확도 변경: $accuracy")
        }
    }

    /** 심박수: BPM > 0 일 때만 콜백 + 착용 판정 입력 */
    private val heartRateListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_HEART_RATE) return
            try {
                val bpm = event.values[0]
                if (bpm > 0f) {
                    lastValidHeartRate = bpm
                    listener.onHeartRateChanged(bpm, event.accuracy)
                    hrDetected = true
                    lastHrTimeMs = SystemClock.uptimeMillis()
                    updateWearingEstimate()
                }
            } catch (e: Exception) { WatchAiboLogger.e(TAG, "심박수 이벤트 처리 오류", e) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            WatchAiboLogger.sensor("심박수", "정확도 변경: $accuracy")
        }
    }

    /** Off-Body: 1.0=착용 중, 0.0=벗음 → 내부 상태만 업데이트 (융합 판정에서 사용) */
    private val offBodyListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT) return
            try {
                offBodyWearing = event.values[0] == 1.0f
                updateWearingEstimate()
            } catch (e: Exception) { WatchAiboLogger.e(TAG, "Off-Body 이벤트 처리 오류", e) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    /** 배터리 상태 변경 BroadcastReceiver */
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

        // 자이로스코프 등록
        registerGyroscope()

        // 심박수 센서 주기적 샘플링 시작
        startPeriodicHeartRate()

        // Off-Body 센서 등록
        registerOffBody()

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
        unregisterGyroscope()
        stopPeriodicHeartRate()
        unregisterOffBody()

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
                registerGyroscope()
                startPeriodicHeartRate()
                registerOffBody()
            }
            SensorPolicy.NO_STEP -> {
                // 걸음 센서만 비활성, 나머지 활성
                registerAccelerometer()
                unregisterStepDetector()
                registerGyroscope()
                startPeriodicHeartRate()
                registerOffBody()
            }
            SensorPolicy.ACCEL_ONLY -> {
                // 가속도계 + 자이로만 (최소 틸트 지원)
                registerAccelerometer()
                unregisterStepDetector()
                registerGyroscope()
                stopPeriodicHeartRate()
                unregisterOffBody()
            }
            SensorPolicy.NONE -> {
                // 모두 비활성
                unregisterAccelerometer()
                unregisterStepDetector()
                unregisterGyroscope()
                stopPeriodicHeartRate()
                unregisterOffBody()
            }
        }
    }

    // ── 센서 등록/해제 헬퍼 ──

    /** 센서 리스너를 등록한다. 이미 등록된 경우 무시. */
    private inline fun registerSensor(
        name: String,
        isRegistered: Boolean,
        sensor: Sensor?,
        sensorListener: android.hardware.SensorEventListener,
        delay: Int,
        onRegistered: () -> Unit
    ) {
        if (isRegistered) return
        sensor?.let {
            val ok = sensorManager?.registerListener(sensorListener, it, delay) ?: false
            if (ok) { onRegistered(); WatchAiboLogger.i(TAG, "$name 등록 완료") }
            else WatchAiboLogger.e(TAG, "$name 등록 실패")
        }
    }

    /** 센서 리스너를 해제한다. 등록되지 않은 경우 무시. */
    private inline fun unregisterSensor(
        name: String,
        isRegistered: Boolean,
        sensorListener: android.hardware.SensorEventListener,
        onUnregistered: () -> Unit
    ) {
        if (!isRegistered) return
        try {
            sensorManager?.unregisterListener(sensorListener)
            onUnregistered()
            WatchAiboLogger.i(TAG, "$name 해제 완료")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "$name 해제 오류", e)
        }
    }

    // ── 센서 개별 등록/해제 ──

    private fun registerAccelerometer() = registerSensor(
        "가속도계", isAccelRegistered, accelerometer,
        accelerometerListener, ACCELEROMETER_DELAY_US
    ) { isAccelRegistered = true }

    private fun unregisterAccelerometer() = unregisterSensor(
        "가속도계", isAccelRegistered, accelerometerListener
    ) { isAccelRegistered = false }

    private fun registerStepDetector() = registerSensor(
        "걸음감지기", isStepRegistered, stepDetector,
        stepDetectorListener, STEP_DETECTOR_DELAY_US
    ) { isStepRegistered = true }

    private fun unregisterStepDetector() = unregisterSensor(
        "걸음감지기", isStepRegistered, stepDetectorListener
    ) { isStepRegistered = false }

    private fun registerGyroscope() = registerSensor(
        "자이로스코프", isGyroRegistered, gyroSensor,
        gyroListener, GYROSCOPE_DELAY_US
    ) { isGyroRegistered = true }

    private fun unregisterGyroscope() = unregisterSensor(
        "자이로스코프", isGyroRegistered, gyroListener
    ) { isGyroRegistered = false }

    private fun registerHeartRate() = registerSensor(
        "심박수", isHeartRateRegistered, heartRateSensor,
        heartRateListener, SensorManager.SENSOR_DELAY_NORMAL
    ) { isHeartRateRegistered = true }

    private fun unregisterHeartRate() = unregisterSensor(
        "심박수", isHeartRateRegistered, heartRateListener
    ) { isHeartRateRegistered = false }

    private fun registerOffBody() = registerSensor(
        "Off-Body", isOffBodyRegistered, offBodySensor,
        offBodyListener, SensorManager.SENSOR_DELAY_NORMAL
    ) { isOffBodyRegistered = true }

    private fun unregisterOffBody() = unregisterSensor(
        "Off-Body", isOffBodyRegistered, offBodyListener
    ) { isOffBodyRegistered = false }

    // ── 심박수 주기적 샘플링 ──

    /**
     * 심박수 센서를 주기적으로 샘플링한다.
     * 30초간 센서를 등록하여 심박수를 측정한 후, 5분간 센서를 해제하여 전력을 절약한다.
     * PPG LED가 상시 발광하는 것을 방지하여 배터리 수명을 크게 개선한다.
     */
    private fun startPeriodicHeartRate() {
        hrPeriodicJob?.cancel()
        hrPeriodicJob = hrCoroutineScope.launch {
            WatchAiboLogger.i(TAG, "심박수 주기적 샘플링 시작 (측정=${HR_MEASURE_DURATION_MS / 1000}초, 휴식=${HR_REST_DURATION_MS / 1000}초)")
            while (isActive) {
                // 측정 단계: 30초간 센서 등록
                WatchAiboLogger.d(TAG, "심박수 측정 시작 (${HR_MEASURE_DURATION_MS / 1000}초간)")
                registerHeartRate()
                delay(HR_MEASURE_DURATION_MS)

                // 휴식 단계: 센서 해제 후 5분 대기
                WatchAiboLogger.d(TAG, "심박수 휴식 시작 (${HR_REST_DURATION_MS / 1000}초간), 마지막 HR=${lastValidHeartRate} bpm")
                unregisterHeartRate()
                delay(HR_REST_DURATION_MS)
            }
        }
    }

    /**
     * 심박수 주기적 샘플링을 중지하고 센서를 해제한다.
     */
    private fun stopPeriodicHeartRate() {
        hrPeriodicJob?.cancel()
        hrPeriodicJob = null
        unregisterHeartRate()
        WatchAiboLogger.d(TAG, "심박수 주기적 샘플링 중지")
    }

    // ── 내부 메서드 ──

    /** 가속도계 이벤트: 로우패스필터 + MotionProcessor 기울기 + 흔들림 + 손목올림 */
    internal fun processAccelerometerEvent(rawX: Float, rawY: Float, rawZ: Float) {
        if (!isFilterInitialized) {
            filteredX = rawX; filteredY = rawY; previousZ = rawZ; isFilterInitialized = true
        }
        filteredX = LOW_PASS_ALPHA * rawX + (1f - LOW_PASS_ALPHA) * filteredX
        filteredY = LOW_PASS_ALPHA * rawY + (1f - LOW_PASS_ALPHA) * filteredY

        motionProcessor.processAccelerometer(rawX, rawY, rawZ)

        tiltEventCount++
        if (tiltEventCount % TILT_LOG_INTERVAL == 0) {
            WatchAiboLogger.sensor("기울기",
                "X=${"%.2f".format(motionProcessor.tiltX)}, Y=${"%.2f".format(motionProcessor.tiltY)} " +
                    "(원시: X=${"%.1f".format(rawX)}, Y=${"%.1f".format(rawY)})")
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastTiltCallbackTimeMs >= TILT_CALLBACK_INTERVAL_MS) {
            lastTiltCallbackTimeMs = now
            try { listener.onTiltChanged(motionProcessor.tiltX, motionProcessor.tiltY) }
            catch (e: Exception) { WatchAiboLogger.e(TAG, "onTiltChanged 콜백 오류", e) }
        }

        if (motionProcessor.detectShake(rawX, rawY, rawZ, now)) {
            try { listener.onShakeDetected() }
            catch (e: Exception) { WatchAiboLogger.e(TAG, "onShakeDetected 콜백 오류", e) }
        }

        // 가속도계 분산 추적 (미착용 감지용)
        val magnitude = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ)
        currentMagnitudeSum += magnitude; currentMagnitudeCount++
        if (now - lastAccelSampleTimeMs >= ACCEL_SAMPLE_INTERVAL_MS) {
            lastAccelSampleTimeMs = now
            accelMagnitudeBuffer[accelBufferIndex] =
                if (currentMagnitudeCount > 0) currentMagnitudeSum / currentMagnitudeCount else magnitude
            accelBufferIndex = (accelBufferIndex + 1) % accelMagnitudeBuffer.size
            if (accelBufferIndex == 0) accelBufferFilled = true
            currentMagnitudeSum = 0f; currentMagnitudeCount = 0
            checkAccelIdle()
        }
        detectWristRaise(rawZ)
        previousZ = rawZ
    }

    /** Z축 급격한 변화 → 손목 올림 감지 (쿨다운 적용) */
    private fun detectWristRaise(currentZ: Float) {
        val zDelta = currentZ - previousZ
        val now = SystemClock.uptimeMillis()
        if (zDelta > WRIST_RAISE_Z_THRESHOLD && (now - lastWristRaiseTime) > WRIST_RAISE_COOLDOWN_MS) {
            lastWristRaiseTime = now
            WatchAiboLogger.sensor("손목올림", "Z축 변화=${"%.2f".format(zDelta)}")
            try { listener.onWristRaise() }
            catch (e: Exception) { WatchAiboLogger.e(TAG, "onWristRaise 콜백 오류", e) }
        }
    }

    /** 가속도계 분산 기반 미착용(정지) 상태 판정 → 내부 상태만 업데이트 */
    private fun checkAccelIdle() {
        val count = if (accelBufferFilled) accelMagnitudeBuffer.size else accelBufferIndex
        if (count < 10) return
        var sum = 0f
        for (i in 0 until count) sum += accelMagnitudeBuffer[i]
        val mean = sum / count
        var varianceSum = 0f
        for (i in 0 until count) { val diff = accelMagnitudeBuffer[i] - mean; varianceSum += diff * diff }
        val variance = varianceSum / count
        val wasIdle = isAccelIdle
        isAccelIdle = variance < ACCEL_IDLE_VARIANCE_THRESHOLD
        if (isAccelIdle != wasIdle) {
            WatchAiboLogger.sensor("AccelIdle",
                "분산: ${if (isAccelIdle) "정지" else "움직임"} (var=${"%.4f".format(variance)})")
        }
        updateWearingEstimate()
    }

    /**
     * 3센서 융합 착용 판정 + 30초 hysteresis.
     * isWearing = offBodyWearing OR accelActive OR hrDetected
     * 미착용 30초 연속 유지 후에야 콜백 호출. 착용 감지 시 즉시 콜백.
     */
    private fun updateWearingEstimate() {
        val now = SystemClock.uptimeMillis()

        // HR 30초 미수신 시 미감지로 전환
        if (hrDetected && (now - lastHrTimeMs) > HR_TIMEOUT_MS) {
            hrDetected = false
        }

        val accelActive = !isAccelIdle
        val currentEstimate = offBodyWearing || accelActive || hrDetected

        if (currentEstimate) {
            // 하나라도 "착용" → 즉시 착용 판정
            if (!fusedWearing) {
                fusedWearing = true
                notWearingSinceMs = 0L
                WatchAiboLogger.i(TAG, "착용 판정: 착용 (offBody=$offBodyWearing, accel=$accelActive, hr=$hrDetected)")
                listener.onWearingStateChanged(true)
            }
            notWearingSinceMs = 0L
        } else {
            // 3개 모두 "미착용" → hysteresis 시작/확인
            if (notWearingSinceMs == 0L) {
                notWearingSinceMs = now
                WatchAiboLogger.d(TAG, "미착용 추정 시작 (30초 대기)")
            }
            val elapsed = now - notWearingSinceMs
            if (elapsed >= WEARING_HYSTERESIS_MS && fusedWearing) {
                fusedWearing = false
                WatchAiboLogger.i(TAG, "착용 판정: 벗음 (${elapsed / 1000}초 연속 미착용)")
                listener.onWearingStateChanged(false)
            }
        }
    }

    private fun resetFilterState() {
        filteredX = 0f; filteredY = 0f; previousZ = GRAVITY
        isFilterInitialized = false; lastWristRaiseTime = 0L
        lastBatteryLevel = -1; tiltEventCount = 0; isCurrentlyCharging = false; lastTiltCallbackTimeMs = 0L
        accelBufferIndex = 0; accelBufferFilled = false
        lastAccelSampleTimeMs = 0L; currentMagnitudeSum = 0f
        currentMagnitudeCount = 0; isAccelIdle = false
        offBodyWearing = true; hrDetected = false; lastHrTimeMs = 0L
        fusedWearing = true; notWearingSinceMs = 0L
        WatchAiboLogger.d(TAG, "필터 상태 초기화")
    }
}

/** Compose Modifier: TicWatch 크라운(로터리) 입력 처리 (양수=시계방향, 음수=반시계방향) */
fun Modifier.watchAiboCrownInput(onRotation: (Float) -> Unit): Modifier {
    return this.onRotaryScrollEvent { event ->
        val scrollPixels = event.verticalScrollPixels
        if (scrollPixels != 0f) {
            WatchAiboLogger.sensor("크라운",
                "회전: ${"%.2f".format(scrollPixels)} (${if (scrollPixels > 0f) "시계방향" else "반시계방향"})")
            try { onRotation(scrollPixels) }
            catch (e: Exception) { WatchAiboLogger.e("SensorHandler", "onRotation 콜백 오류", e) }
        }
        true
    }
}
