package com.watchaibo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material3.Text
import com.watchaibo.notification.NotificationRepository
import com.watchaibo.util.WatchAiboLogger

/**
 * 메시지 상세 화면.
 * 전체 메시지를 표시하고 읽음 처리한다.
 */
@Composable
fun MessageDetailScreen(
    messageId: String,
    onBack: () -> Unit
) {
    val message = NotificationRepository.getMessage(messageId)

    if (message == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "Message not found", color = Color.Gray)
        }
        return
    }

    // 읽음 처리
    LaunchedEffect(messageId) {
        NotificationRepository.markAsRead(messageId)
        WatchAiboLogger.d("MessageDetail", "Marked as read: $messageId")
    }

    val emoji = getEmotionEmoji(message.emotion)
    val timeText = formatRelativeTime(message.timestamp)

    ScalingLazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 32.dp,
            bottom = 32.dp,
            start = 12.dp,
            end = 12.dp
        )
    ) {
        item {
            Text(
                text = "$emoji ${message.emotion}",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        item {
            Text(
                text = timeText,
                color = Color.DarkGray,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        item {
            Text(
                text = message.text,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}
