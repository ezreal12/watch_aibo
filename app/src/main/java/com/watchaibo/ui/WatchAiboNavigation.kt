package com.watchaibo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.watchaibo.notification.NotificationRepository
import com.watchaibo.util.WatchAiboLogger

/**
 * watch_aibo 앱의 네비게이션 컨트롤러.
 *
 * 3개 화면을 관리:
 * - robot_eye: 로봇 눈 메인 화면 (+ 알림 배지)
 * - messages: 메시지 리스트
 * - detail/{id}: 메시지 상세
 */

object NavRoute {
    const val ROBOT_EYE = "robot_eye"
    const val MESSAGES = "messages"
    const val MESSAGE_DETAIL = "detail/{id}"

    fun messageDetail(id: String) = "detail/$id"
}

@Composable
fun WatchAiboNavigation(
    isAmbient: Boolean,
    isLowBitAmbient: Boolean,
    burnInProtectionRequired: Boolean
) {
    val navController = rememberSwipeDismissableNavController()
    val unreadCount by NotificationRepository.unreadCount.collectAsState()

    WatchAiboLogger.d("Navigation", "WatchAiboNavigation composed, unread=$unreadCount")

    SwipeDismissableNavHost(
        navController = navController,
        startDestination = NavRoute.ROBOT_EYE
    ) {
        composable(NavRoute.ROBOT_EYE) {
            RobotEyeScreen(
                isAmbient = isAmbient,
                isLowBitAmbient = isLowBitAmbient,
                burnInProtectionRequired = burnInProtectionRequired,
                onNotificationTap = {
                    navController.navigate(NavRoute.MESSAGES)
                }
            )
        }

        composable(NavRoute.MESSAGES) {
            MessageListScreen(
                onMessageTap = { messageId ->
                    navController.navigate(NavRoute.messageDetail(messageId))
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(NavRoute.MESSAGE_DETAIL) { backStackEntry ->
            val messageId = backStackEntry.arguments?.getString("id") ?: return@composable
            MessageDetailScreen(
                messageId = messageId,
                onBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
