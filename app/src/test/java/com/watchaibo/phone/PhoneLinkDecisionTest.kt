package com.watchaibo.phone

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 폰 연결 판정 회귀 테스트.
 *
 * 실제 장애: BT 를 끊어도 Wear 노드가 Wi-Fi/클라우드로 보여 연결로 오판했고,
 * 반대로 GATT 프로브를 쓰자 BT 가 연결돼 있는데도 미연결로 오판했다.
 * 판정은 반드시 "노드 존재 + isNearby" 로만 결정한다.
 */
class PhoneLinkDecisionTest {

    @Test
    fun `BT 로 직접 연결된 노드가 있으면 연결`() {
        assertTrue(PhoneLinkDecision.isPhoneConnected(nodeCount = 1, anyNodeNearby = true))
    }

    @Test
    fun `노드는 보이지만 nearby 가 아니면 미연결 (Wi-Fi,클라우드 릴레이)`() {
        assertFalse(PhoneLinkDecision.isPhoneConnected(nodeCount = 1, anyNodeNearby = false))
    }

    @Test
    fun `노드가 없으면 미연결`() {
        assertFalse(PhoneLinkDecision.isPhoneConnected(nodeCount = 0, anyNodeNearby = false))
    }

    @Test
    fun `여러 노드 중 하나라도 nearby 면 연결`() {
        assertTrue(PhoneLinkDecision.isPhoneConnected(nodeCount = 3, anyNodeNearby = true))
    }

    @Test
    fun `노드가 없는데 nearby 플래그가 true 인 모순 상황은 미연결`() {
        assertFalse(PhoneLinkDecision.isPhoneConnected(nodeCount = 0, anyNodeNearby = true))
    }
}
