package com.watchaibo.engine

/**
 * 1D Perlin Noise 구현체.
 *
 * MusicModeController의 리듬 시뮬레이션과 비주얼라이저에서 사용하는
 * 자연스러운 랜덤 변화를 생성한다.
 */
object SimplePerlinNoise {

    private val PERM = IntArray(512)

    init {
        val base = IntArray(256) { it }
        base.shuffle()
        for (i in 0 until 512) PERM[i] = base[i % 256]
    }

    /**
     * 1D Perlin noise 값을 반환한다.
     * @param x 입력 좌표
     * @return -1~1 범위의 노이즈 값
     */
    fun noise1D(x: Float): Float {
        val xi = if (x >= 0) x.toInt() else x.toInt() - 1
        val xf = x - xi
        val u = fade(xf)
        val a = PERM[xi and 255]
        val b = PERM[(xi + 1) and 255]
        return lerp(grad1D(a, xf), grad1D(b, xf - 1f), u)
    }

    private fun fade(t: Float): Float = t * t * t * (t * (t * 6f - 15f) + 10f)

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun grad1D(hash: Int, x: Float): Float = if (hash and 1 == 0) x else -x
}
