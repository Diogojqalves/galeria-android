package com.galeria.app.editor

/**
 * Colour adjustments as 4x5 colour matrices (android.graphics.ColorMatrix layout, offsets in 0..255).
 * Pure Kotlin, unit-tested. Slider values are −100..+100.
 */
object AdjustMath {

    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    /** Returns a ∘ b (apply [b] first, then [a]). */
    fun concat(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(20)
        for (i in 0 until 4) {
            for (j in 0 until 5) {
                var sum = 0f
                for (k in 0 until 4) sum += a[i * 5 + k] * b[k * 5 + j]
                if (j == 4) sum += a[i * 5 + 4]
                r[i * 5 + j] = sum
            }
        }
        return r
    }

    /** [v] in −1..1: adds up to ±40 % of full scale to R, G and B. */
    fun brightness(v: Float): FloatArray = identity().also {
        val o = v * 0.4f * 255f
        it[4] = o; it[9] = o; it[14] = o
    }

    /** [v] in −1..1: scales around mid-grey; −1 → 0.3x, +1 → 2x. */
    fun contrast(v: Float): FloatArray {
        val k = if (v >= 0f) 1f + v else 1f + v * 0.7f
        val t = 128f * (1f - k)
        return floatArrayOf(
            k, 0f, 0f, 0f, t,
            0f, k, 0f, 0f, t,
            0f, 0f, k, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** [v] in −1..1: −1 → greyscale, +1 → double saturation (Rec. 709 luma). */
    fun saturation(v: Float): FloatArray {
        val s = 1f + v
        val lr = 0.2126f * (1f - s)
        val lg = 0.7152f * (1f - s)
        val lb = 0.0722f * (1f - s)
        return floatArrayOf(
            lr + s, lg, lb, 0f, 0f,
            lr, lg + s, lb, 0f, 0f,
            lr, lg, lb + s, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** [v] in −1..1: positive = warmer (more red, less blue), negative = cooler. */
    fun warmth(v: Float): FloatArray = identity().also {
        it[4] = v * 30f
        it[9] = v * 8f
        it[14] = -v * 30f
    }

    /** Combined matrix for slider values in −100..100, or null when every value is 0 (no-op). */
    fun matrix(brightness: Float, contrast: Float, saturation: Float, warmth: Float): FloatArray? {
        if (brightness == 0f && contrast == 0f && saturation == 0f && warmth == 0f) return null
        var m = saturation(saturation / 100f)
        m = concat(contrast(contrast / 100f), m)
        m = concat(brightness(brightness / 100f), m)
        m = concat(warmth(warmth / 100f), m)
        return m
    }

    /** Applies [m] to an RGBA colour (0..255 each), clamping like Android does. */
    fun apply(m: FloatArray, r: Float, g: Float, b: Float, a: Float = 255f): FloatArray {
        val v = floatArrayOf(r, g, b, a)
        return FloatArray(4) { i ->
            (m[i * 5] * v[0] + m[i * 5 + 1] * v[1] + m[i * 5 + 2] * v[2] + m[i * 5 + 3] * v[3] + m[i * 5 + 4])
                .coerceIn(0f, 255f)
        }
    }
}
