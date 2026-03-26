package com.watchaibo.power

import com.watchaibo.util.WatchAiboLogger

private const val TAG = "PowerProfile"

/** 애니메이션 수준 */
enum class AnimationLevel {
    FULL,       // 모든 애니메이션 (깜빡임, 시선, 바운스, 어지러움)
    REDUCED,    // 바운스/어지러움 제거, 시선+깜빡임만
    MINIMAL,    // 깜빡임만
    STATIC,     // 정적 (애니메이션 없음)
    DEAD        // DEAD 표정 고정
}

/** 센서 활성화 정책 */
enum class SensorPolicy {
    ALL,        // 가속도계 + 걸음 + 배터리
    NO_STEP,    // 가속도계 + 배터리 (걸음 비활성)
    ACCEL_ONLY, // 가속도계만
    NONE        // 모두 비활성
}

/** 전력 프로필 - 배터리 레벨에 따른 시스템 설정 */
data class PowerProfile(
    /** 활성 애니메이션 시 프레임 간격 (ms). 16=60fps, 33=30fps, 66=15fps */
    val activeFrameIntervalMs: Long,
    /** 대기(idle) 시 프레임 간격 (ms) */
    val idleFrameIntervalMs: Long,
    /** 글로우 강도 (0.0=꺼짐, 1.0=최대) */
    val glowIntensity: Float,
    /** 애니메이션 수준 */
    val animationLevel: AnimationLevel,
    /** 센서 정책 */
    val sensorPolicy: SensorPolicy,
    /** 밝기 배율 (0.0~1.0) */
    val brightnessMultiplier: Float
)

/**
 * 배터리 레벨과 충전 상태에 따라 적절한 PowerProfile을 결정하는 매니저.
 *
 * 5단계 배터리 프로필:
 * - >50%: 풀 파워 (60/15fps, 글로우 100%)
 * - 20-50%: 중간 (30/10fps, 글로우 70%)
 * - 10-20%: 절약 (15/5fps, 글로우 40%)
 * - 5-10%: 위험 (5fps, 글로우 20%)
 * - <5%: 치명적 (1fps, 글로우 10%, DEAD)
 * - 충전 중: 항상 풀 파워
 */
class PowerProfileManager {
    companion object {
        // 풀 파워 프로필 (충전 중 또는 배터리 >50%)
        val FULL_POWER = PowerProfile(
            activeFrameIntervalMs = 16L,
            idleFrameIntervalMs = 66L,
            glowIntensity = 1.0f,
            animationLevel = AnimationLevel.FULL,
            sensorPolicy = SensorPolicy.ALL,
            brightnessMultiplier = 1.0f
        )

        val MODERATE = PowerProfile(
            activeFrameIntervalMs = 33L,
            idleFrameIntervalMs = 100L,
            glowIntensity = 0.7f,
            animationLevel = AnimationLevel.REDUCED,
            sensorPolicy = SensorPolicy.NO_STEP,
            brightnessMultiplier = 0.8f
        )

        val LOW_POWER = PowerProfile(
            activeFrameIntervalMs = 66L,
            idleFrameIntervalMs = 200L,
            glowIntensity = 0.4f,
            animationLevel = AnimationLevel.MINIMAL,
            sensorPolicy = SensorPolicy.ACCEL_ONLY,
            brightnessMultiplier = 0.6f
        )

        val CRITICAL = PowerProfile(
            activeFrameIntervalMs = 200L,
            idleFrameIntervalMs = 200L,
            glowIntensity = 0.2f,
            animationLevel = AnimationLevel.STATIC,
            sensorPolicy = SensorPolicy.NONE,
            brightnessMultiplier = 0.4f
        )

        val EMERGENCY = PowerProfile(
            activeFrameIntervalMs = 1000L,
            idleFrameIntervalMs = 1000L,
            glowIntensity = 0.1f,
            animationLevel = AnimationLevel.DEAD,
            sensorPolicy = SensorPolicy.NONE,
            brightnessMultiplier = 0.2f
        )
    }

    /** 현재 적용 중인 프로필 */
    var currentProfile: PowerProfile = FULL_POWER
        private set

    /** 현재 배터리 레벨 (0-100) */
    var batteryLevel: Int = 100
        private set

    /** 충전 중 여부 */
    var isCharging: Boolean = false
        private set

    /**
     * 배터리 상태를 업데이트하고 적절한 프로필을 선택한다.
     * @return 프로필이 변경되었으면 true
     */
    fun updateBattery(level: Int, charging: Boolean): Boolean {
        val previousProfile = currentProfile
        batteryLevel = level.coerceIn(0, 100)
        isCharging = charging

        currentProfile = determineProfile()

        val changed = previousProfile != currentProfile
        if (changed) {
            WatchAiboLogger.i(TAG, "프로필 변경: 배터리=${batteryLevel}%, 충전=$isCharging → " +
                "fps=${currentProfile.activeFrameIntervalMs}/${currentProfile.idleFrameIntervalMs}ms, " +
                "글로우=${"%.0f".format(currentProfile.glowIntensity * 100)}%, " +
                "애니메이션=${currentProfile.animationLevel}, " +
                "센서=${currentProfile.sensorPolicy}")
        }

        return changed
    }

    private fun determineProfile(): PowerProfile {
        if (isCharging) {
            WatchAiboLogger.d(TAG, "충전 중 → 풀 파워 프로필")
            return FULL_POWER
        }

        return when {
            batteryLevel > 50 -> FULL_POWER
            batteryLevel > 20 -> MODERATE
            batteryLevel > 10 -> LOW_POWER
            batteryLevel > 5  -> CRITICAL
            else              -> EMERGENCY
        }
    }
}
