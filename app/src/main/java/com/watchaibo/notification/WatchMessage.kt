package com.watchaibo.notification

import java.util.UUID

/**
 * 워치에 표시할 알림 메시지.
 * Phone의 LLM 에이전트가 보낸 작업 완료/알림 메시지를 저장한다.
 */
data class WatchMessage(
    val id: String = UUID.randomUUID().toString(),
    val emotion: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
)
