package com.watchaibo.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.watchaibo.util.WatchAiboLogger

/**
 * 로봇 눈 화면 위에 오버레이되는 알림 배지.
 *
 * 기능:
 * - 안읽은 메시지 수 표시
 * - 새 메시지 도착 시 바운스 애니메이션
 * - 글로우 펄스 (3초 주기)
 * - 탭 → 메시지 리스트로 이동
 */
@Composable
fun NotificationBadge(
    count: Int,
    glowColor: Color,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (count <= 0) return

    // 새 메시지 도착 시 바운스
    val bounceScale = remember { Animatable(1f) }
    var previousCount by remember { mutableIntStateOf(count) }

    LaunchedEffect(count) {
        if (count > previousCount) {
            bounceScale.animateTo(1.3f, tween(150))
            bounceScale.animateTo(1.0f, tween(200))
            WatchAiboLogger.d("NotifBadge", "Bounce animation: count $previousCount → $count")
        }
        previousCount = count
    }

    // 글로우 펄스 (3초 주기)
    val glowAlpha by rememberInfiniteTransition(label = "glow").animateFloat(
        initialValue = 0.5f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )

    Box(
        modifier = modifier
            .scale(bounceScale.value)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClick = {
                WatchAiboLogger.d("NotifBadge", "Badge tapped, count=$count")
                onTap()
            })
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // 벨 아이콘 (텍스트로 대체 - Material Icons 의존성 없이)
            Text(
                text = "🔔",
                fontSize = 14.sp,
                color = glowColor.copy(alpha = glowAlpha)
            )
            // 카운터
            Text(
                text = if (count > 99) "99+" else count.toString(),
                color = glowColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
