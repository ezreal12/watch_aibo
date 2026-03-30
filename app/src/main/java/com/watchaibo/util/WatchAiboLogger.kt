package com.watchaibo.util

import android.content.Context
import android.util.Log
import com.watchaibo.BuildConfig
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Watch Aibo 전용 로깅 유틸리티.
 * 모든 컴포넌트에서 이 유틸리티를 사용하여 일관된 로그 포맷을 유지한다.
 *
 * 로그 태그 형식: "WatchAibo:<ComponentTag>"
 * 예: "WatchAibo:EyeRenderer", "WatchAibo:BlinkCtrl"
 *
 * 파일 로깅:
 *   - init(context)로 초기화하면 logcat + 파일 듀얼 출력
 *   - 파일 위치: /data/data/com.watchaibo/files/watchaibo_log.txt
 *   - 사이즈 로테이션: 1MB 도달 시 watchaibo_log_prev.txt로 교체
 *   - ADB 재연결 후 adb pull로 회수 가능
 */
object WatchAiboLogger {
    private const val APP_TAG = "WatchAibo"

    // ── 파일 로깅 설정 ──
    private const val LOG_FILE_NAME = "watchaibo_log.txt"
    private const val LOG_PREV_FILE_NAME = "watchaibo_log_prev.txt"
    private const val MAX_FILE_SIZE_BYTES = 1_000_000L  // 1MB
    // Release 빌드에서는 INFO 이상만 파일 기록 (센서/애니메이션 DEBUG 로그 제외)
    private val FILE_LOG_MIN_LEVEL = if (BuildConfig.DEBUG) 1 else 2  // 0=ALL, 1=DEBUG 이상, 2=INFO 이상
    private const val FLUSH_INTERVAL_LINES = 50  // N줄마다 flush (BufferedWriter 8KB 버퍼 활용)

    private var writer: BufferedWriter? = null
    private var linesSinceFlush = 0
    private var logFile: File? = null
    private var prevLogFile: File? = null
    private var isFileLoggingEnabled = false
    private val dateFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val lock = Any()

    /**
     * 파일 로깅 초기화. Application 또는 MainActivity.onCreate()에서 호출.
     * 이후 모든 로그가 logcat + 파일에 동시 기록된다.
     */
    fun init(context: Context) {
        synchronized(lock) {
            try {
                val filesDir = context.filesDir
                logFile = File(filesDir, LOG_FILE_NAME)
                prevLogFile = File(filesDir, LOG_PREV_FILE_NAME)
                writer = BufferedWriter(FileWriter(logFile, true), 8192)
                isFileLoggingEnabled = true
                writeToFile("I", "Logger", "파일 로깅 초기화 완료 (${logFile?.absolutePath})")
            } catch (e: Exception) {
                Log.e("$APP_TAG:Logger", "파일 로깅 초기화 실패", e)
                isFileLoggingEnabled = false
            }
        }
    }

    /** Debug 레벨 - 개발 중 상세 정보 */
    fun d(tag: String, message: String) {
        Log.d("$APP_TAG:$tag", message)
        writeToFile("D", tag, message)
    }

    /** Info 레벨 - 주요 상태 변경, 초기화/해제 */
    fun i(tag: String, message: String) {
        Log.i("$APP_TAG:$tag", message)
        writeToFile("I", tag, message)
    }

    /** Warning 레벨 - 예상치 못한 상황이지만 계속 동작 */
    fun w(tag: String, message: String) {
        Log.w("$APP_TAG:$tag", message)
        writeToFile("W", tag, message)
    }

    /** Error 레벨 - 오류 발생, 스택트레이스 포함 가능 */
    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$APP_TAG:$tag", message, throwable)
            writeToFile("E", tag, "$message\n${throwable.stackTraceToString()}")
        } else {
            Log.e("$APP_TAG:$tag", message)
            writeToFile("E", tag, message)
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

    /** 파일 로깅 종료. 앱 종료 시 호출 권장. */
    fun shutdown() {
        synchronized(lock) {
            try {
                writeToFile("I", "Logger", "파일 로깅 종료")
                writer?.flush()
                writer?.close()
            } catch (_: Exception) {}
            writer = null
            linesSinceFlush = 0
            isFileLoggingEnabled = false
        }
    }

    // ── 내부: 파일 쓰기 ──

    private fun writeToFile(level: String, tag: String, message: String) {
        if (!isFileLoggingEnabled) return
        // 레벨 필터링: FILE_LOG_MIN_LEVEL 미만은 파일에 기록하지 않음
        val levelValue = when (level) {
            "D" -> 1; "I" -> 2; "W" -> 3; "E" -> 4; else -> 0
        }
        if (levelValue < FILE_LOG_MIN_LEVEL) return
        synchronized(lock) {
            try {
                val timestamp = dateFormat.format(Date())
                val line = "$timestamp $level/$APP_TAG:$tag: $message\n"
                writer?.write(line)
                linesSinceFlush++

                // ERROR 이상은 즉시 flush, 그 외는 N줄마다 flush
                if (levelValue >= 4 || linesSinceFlush >= FLUSH_INTERVAL_LINES) {
                    writer?.flush()
                    linesSinceFlush = 0
                }

                // 사이즈 로테이션 체크
                checkRotation()
            } catch (e: Exception) {
                // 파일 쓰기 실패 시 logcat에만 기록하고 계속
                Log.w("$APP_TAG:Logger", "파일 쓰기 실패: ${e.message}")
                isFileLoggingEnabled = false
            }
        }
    }

    private fun checkRotation() {
        val file = logFile ?: return
        if (file.length() < MAX_FILE_SIZE_BYTES) return

        try {
            writer?.flush()
            writer?.close()
            linesSinceFlush = 0

            // 현재 파일 → prev 파일로 교체
            val prev = prevLogFile ?: return
            if (prev.exists()) prev.delete()
            file.renameTo(prev)

            // 새 파일 생성
            writer = BufferedWriter(FileWriter(file, false), 8192)
            writeToFile("I", "Logger", "로그 로테이션 완료 (이전 파일: ${prev.name})")
        } catch (e: Exception) {
            Log.w("$APP_TAG:Logger", "로그 로테이션 실패: ${e.message}")
        }
    }
}
