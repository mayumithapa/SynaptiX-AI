package com.synaptix.ai.capture;

import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;

/**
 * 64-bit average-hash perceptual hash.
 *
 * Steps: downscale to 8x8 greyscale, compute mean luminance, each pixel becomes a bit
 * (1 if above mean, 0 otherwise). Hamming distance between two hashes approximates
 * perceptual difference and is robust to tiny pixel noise, sub-pixel scrolls, and
 * JPEG artefacts.
 *
 * Trade-off: an 8x8 hash misses small but semantically important changes
 * (a tiny icon toggling on/off). For a computer-use agent that's acceptable because
 * the inference engine re-verifies via a fresh capture at execution time.
 *
 * Non-final so {@link OpenCvScreenChangeDetector} can override via @Primary when the
 * OpenCV path is enabled.
 */
@Component
public class ScreenChangeDetector {

    private static final int SIZE = 8;

    public long hash(BufferedImage image) {
        BufferedImage small = resize(image, SIZE, SIZE);
        int[] luma = new int[SIZE * SIZE];
        long sum = 0;
        for (int y = 0, i = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++, i++) {
                int rgb = small.getRGB(x, y);
                int r = (rgb >> 16) & 0xff, g = (rgb >> 8) & 0xff, b = rgb & 0xff;
                int l = (r * 299 + g * 587 + b * 114) / 1000;
                luma[i] = l;
                sum += l;
            }
        }
        long mean = sum / luma.length;
        long bits = 0L;
        for (int i = 0; i < luma.length; i++) {
            if (luma[i] > mean) bits |= (1L << i);
        }
        return bits;
    }

    public int distance(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    /** Returns true if the two hashes differ enough to count as "meaningful change". */
    public boolean changed(long a, long b, double threshold) {
        int maxBits = SIZE * SIZE;
        return (distance(a, b) / (double) maxBits) >= threshold;
    }

    private BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = dst.createGraphics();
        try {
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return dst;
    }
}
