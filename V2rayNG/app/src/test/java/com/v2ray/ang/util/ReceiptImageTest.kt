package com.v2ray.ang.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The bounds arithmetic of the receipt compressor. Decoding a Bitmap needs the Android framework,
 * so only [ReceiptImage.sampleSizeFor] is exercised here; the compression itself is covered by the
 * device check that uploads a real photo.
 */
class ReceiptImageTest {

    @Test
    fun smallImagesAreDecodedAtFullResolution() {
        assertEquals(1, ReceiptImage.sampleSizeFor(width = 800, height = 600, maxDimension = 1600))
        assertEquals(1, ReceiptImage.sampleSizeFor(width = 1600, height = 1600, maxDimension = 1600))
    }

    @Test
    fun largeImagesAreSampledDownToTheLimit() {
        // 4000x3000 halves to 2000x1500 and then to 1000x750, so one side stays above 1600 only
        // at the first step: the largest power of two that keeps a side >= 1600 is 2.
        assertEquals(2, ReceiptImage.sampleSizeFor(width = 4000, height = 3000, maxDimension = 1600))
        assertEquals(4, ReceiptImage.sampleSizeFor(width = 8000, height = 6000, maxDimension = 1600))
    }

    @Test
    fun theSampleSizeIsAlwaysAPowerOfTwo() {
        for (side in intArrayOf(1599, 1600, 3200, 3201, 6400, 12_000)) {
            val sample = ReceiptImage.sampleSizeFor(width = side, height = side, maxDimension = 1600)
            var power = sample
            while (power > 1) {
                assertEquals(0, power % 2)
                power /= 2
            }
        }
    }

    @Test
    fun unreadableBoundsFallBackToNoSampling() {
        assertEquals(1, ReceiptImage.sampleSizeFor(width = 0, height = 4000, maxDimension = 1600))
        assertEquals(1, ReceiptImage.sampleSizeFor(width = 4000, height = -1, maxDimension = 1600))
        assertEquals(1, ReceiptImage.sampleSizeFor(width = 4000, height = 4000, maxDimension = 0))
    }
}
