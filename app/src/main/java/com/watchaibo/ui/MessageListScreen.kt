package com.watchaibo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Text
import com.watchaibo.notification.NotificationRepository
import com.watchaibo.notification.WatchMessage
import com.watchaibo.util.WatchAiboLogger
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * 에이전트 알림 메시지 리스트 화면.
 * ScalingLazyColumn으로 메시지 목록을 표시한다.
 */
@Composable
fun MessageListScreen(
    onMessageTap: (String) -> Unit,
    onBack: () -> Unit
) {
    val messages by NotificationRepository.messages.collectAsState()
    val listState = rememberScalingLazyListState()

    val context = LocalContext.current
    LaunchedEffect(Unit) {
        // 권한은 런처 기동 시가 아니라 사용자가 알림 목록을 열 때 1회 요청한다.
        // (HOME 앱 onCreate 에서 요청하면 부팅 직후 다이얼로그가 런처를 가린다)
        val activity = context.findActivity() ?: return@LaunchedEffect

        val missing = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            missing += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            missing += Manifest.permission.BLUETOOTH_CONNECT
        }

        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(activity, missing.toTypedArray(), 1001)
        }
    }

    WatchAiboLogger.d("MessageList", "Rendering ${messages.size} messages")

    if (messages.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No messages",
                color = Color.Gray,
                fontSize = 14.sp
            )
        }
    } else {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 28.dp,
                bottom = 28.dp,
                start = 8.dp,
                end = 8.dp
            )
        ) {
            items(
                items = messages,
                key = { it.id }
            ) { message ->
                MessageListItem(
                    message = message,
                    onTap = { onMessageTap(message.id) }
                )
            }
        }
    }
}

@Composable
private fun MessageListItem(
    message: WatchMessage,
    onTap: () -> Unit
) {
    val emoji = getEmotionEmoji(message.emotion)
    val textColor = if (message.isRead) Color.Gray else Color.White
    val fontWeight = if (message.isRead) FontWeight.Normal else FontWeight.Bold
    val timeText = formatRelativeTime(message.timestamp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = emoji,
            fontSize = 18.sp,
            modifier = Modifier.padding(end = 8.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = message.text,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = fontWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timeText,
                color = Color.DarkGray,
                fontSize = 11.sp
            )
        }
    }
}

/** 감정 -> 이모지 매핑 */
internal fun getEmotionEmoji(emotion: String): String {
    return when (emotion.uppercase()) {
        "HAPPY" -> "\uD83D\uDE0A"
        "SAD" -> "\uD83D\uDE22"
        "ANGRY" -> "\uD83D\uDE20"
        "SURPRISED" -> "\uD83D\uDE2E"
        "CURIOUS" -> "\uD83E\uDD14"
        "LOVE" -> "\u2764\uFE0F"
        "STAR" -> "\u2B50"
        "SLEEPY" -> "\uD83D\uDE34"
        "DIZZY" -> "\uD83D\uDE35"
        else -> "\uD83E\uDD16"
    }
}

/** 상대 시간 포맷 (예: "2m ago") */
internal fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> "just now"
        diff < 3_600_000 -> "${diff / 60_000}m ago"
        diff < 86_400_000 -> "${diff / 3_600_000}h ago"
        else -> "${diff / 86_400_000}d ago"
    }
}


/** Compose Context 에서 권한 요청 가능한 Activity 를 찾는다. */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}