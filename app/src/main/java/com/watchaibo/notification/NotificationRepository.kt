package com.watchaibo.notification

import com.watchaibo.util.WatchAiboLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 워치 알림 메시지 저장소.
 * 인메모리 싱글턴으로 앱 전체에서 단일 인스턴스를 공유한다.
 * Phase 3에서 SharedPreferences 영속화를 추가할 예정.
 */
object NotificationRepository {

    private const val TAG = "NotificationRepo"
    private const val MAX_MESSAGES = 50

    private val _messages = MutableStateFlow<List<WatchMessage>>(emptyList())

    /** 전체 메시지 목록 (최신 먼저) */
    val messages: StateFlow<List<WatchMessage>> = _messages

    private val _unreadCount = MutableStateFlow(0)

    /** 안읽은 메시지 수 */
    val unreadCount: StateFlow<Int> = _unreadCount

    /**
     * 새 메시지를 추가한다.
     * 최대 [MAX_MESSAGES]개를 보관하며, 초과 시 가장 오래된 것을 삭제한다.
     */
    fun addMessage(emotion: String, text: String) {
        val message = WatchMessage(emotion = emotion, text = text)
        val updated = listOf(message) + _messages.value
        _messages.value = if (updated.size > MAX_MESSAGES) {
            updated.take(MAX_MESSAGES)
        } else {
            updated
        }
        refreshUnreadCount()
        WatchAiboLogger.i(TAG, "Message added: [$emotion] $text")
    }

    /**
     * 특정 메시지를 읽음 처리한다.
     */
    fun markAsRead(id: String) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == id) msg.copy(isRead = true) else msg
        }
        refreshUnreadCount()
    }

    /**
     * 전체 메시지를 읽음 처리한다.
     */
    fun markAllAsRead() {
        _messages.value = _messages.value.map { it.copy(isRead = true) }
        refreshUnreadCount()
    }

    /**
     * ID로 메시지를 조회한다.
     */
    fun getMessage(id: String): WatchMessage? {
        return _messages.value.find { it.id == id }
    }

    /**
     * 전체 메시지를 삭제한다.
     */
    fun clearAll() {
        _messages.value = emptyList()
        refreshUnreadCount()
        WatchAiboLogger.i(TAG, "All messages cleared")
    }

    private fun refreshUnreadCount() {
        _unreadCount.value = _messages.value.count { !it.isRead }
    }
}
