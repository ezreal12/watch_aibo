package com.watchaibo.phone

/**
 * 폰 연결 판정 로직 (Android 의존성 없음 — JVM 단위 테스트 가능).
 *
 * 근거:
 * - Wear Data Layer 의 `connectedNodes` 는 Wi-Fi/클라우드 릴레이로도 노드가 보인다.
 * - `Node.isNearby` 는 "직접 Bluetooth 로 연결된 노드"만 true 이다.
 * - 따라서 "폰이 BT 로 연결되어 있는가" = 노드가 존재하고 그중 하나라도 nearby 인가.
 *
 * @see <a href="https://developers.google.com/android/reference/com/google/android/gms/wearable/Node">Node reference</a>
 */
object PhoneLinkDecision {

    /**
     * @param nodeCount `NodeClient.connectedNodes` 결과 개수
     * @param anyNodeNearby 노드 중 `isNearby == true` 가 하나라도 있는지
     * @return 폰이 블루투스로 연결되어 있으면 true
     */
    fun isPhoneConnected(nodeCount: Int, anyNodeNearby: Boolean): Boolean {
        return nodeCount > 0 && anyNodeNearby
    }
}
