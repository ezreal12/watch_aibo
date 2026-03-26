package com.watchaibo.util

import android.util.Log

/**
 * Watch Aibo 전용 로깅 유틸리티.
 * 모든 컴포넌트에서 이 유틸리티를 사용하여 일관된 로그 포맷을 유지한다.
 *
 * 로그 태그 형식: "WatchAibo:<ComponentTag>"
 * 예: "WatchAibo:EyeRenderer", "WatchAibo:BlinkCtrl"
 */
object WatchAiboLogger {
    private const val APP_TAG = "WatchAibo"

    /** Debug 레벨 - 개발 중 상세 정보 */
    fun d(tag: String, message: String) {
        Log.d("$APP_TAG:$tag", message)
    }

    /** Info 레벨 - 주요 상태 변경, 초기화/해제 */
    fun i(tag: String, message: String) {
        Log.i("$APP_TAG:$tag", message)
    }

    /** Warning 레벨 - 예상치 못한 상황이지만 계속 동작 */
    fun w(tag: String, message: String) {
        Log.w("$APP_TAG:$tag", message)
    }

    /** Error 레벨 - 오류 발생, 스택트레이스 포함 가능 */
    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$APP_TAG:$tag", message, throwable)
        } else {
            Log.e("$APP_TAG:$tag", message)
        }
    }

    /** 감정 전환 전용 로그 */
    fun emotion(from: String, to: String, trigger: String) {
        i("Emotion", "전환: $from → $to (트리거: $trigger)")
    }

    /** 성격 모드 전환 전용 로그 */
    fun personality(from: String, to: String, reason: String) {
        i("Behavior", "성격 변경: $from → $to (이유: $reason)")
    }

    /** 센서 이벤트 로그 */
    fun sensor(sensorName: String, message: String) {
        d("Sensor:$sensorName", message)
    }

    /** 터치 이벤트 로그 */
    fun touch(eventType: String, details: String = "") {
        d("Touch", "$eventType ${if (details.isNotEmpty()) "| $details" else ""}")
    }

    /** 애니메이션 상태 로그 */
    fun anim(component: String, message: String) {
        d("Anim:$component", message)
    }
}
