package com.watchaibo.engine

/**
 * EmotionEngine 싱글턴 홀더.
 * RobotEyeScreen에서 EmotionEngine 생성 시 등록하고,
 * PhoneMessageListener에서 접근한다.
 */
object EmotionEngineHolder {
    var engine: EmotionEngine? = null
}
