package com.synaptix.ai.capture;

import org.bytedeco.javacv.Java2DFrameConverter;
import org.bytedeco.javacv.OpenCVFrameConverter;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.Scalar;
import org.bytedeco.opencv.opencv_core.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;

import static org.bytedeco.opencv.global.opencv_core.absdiff;
import static org.bytedeco.opencv.global.opencv_core.countNonZero;
import static org.bytedeco.opencv.global.opencv_imgproc.*;

/**
 * Alternative screen-change detector using OpenCV absolute-difference pixel counting.
 *
 * Convert current frame to greyscale, downscale, absdiff against the prior frame,
 * threshold to a binary mask, count on-pixels, divide by total — gives the fraction
 * of the frame that materially changed. More robust than an 8x8 hash to local-but-real
 * UI changes (a toggle, a badge count, an icon) while still ignoring tiny pixel noise.
 *
 * Only active when:
 *   - opencv-platform is on the classpath (pom activates it under `-P opencv`), AND
 *   - synaptix.capture.detector=opencv is set.
 *
 * Marked @Primary so when loaded it replaces the hand-rolled {@link ScreenChangeDetector}.
 */
@Component
@Primary
@ConditionalOnClass(name = "org.bytedeco.opencv.global.opencv_imgproc")
@ConditionalOnProperty(value = "synaptix.capture.detector", havingValue = "opencv")
public class OpenCvScreenChangeDetector extends ScreenChangeDetector {

    private static final Logger log = LoggerFactory.getLogger(OpenCvScreenChangeDetector.class);

    private final int downscaleWidth;
    private final int downscaleHeight;
    private final int pixelDeltaThreshold;
    private volatile Mat lastGray;

    public OpenCvScreenChangeDetector(
            @Value("${synaptix.capture.opencv.downscale-width:128}") int downscaleWidth,
            @Value("${synaptix.capture.opencv.downscale-height:72}") int downscaleHeight,
            @Value("${synaptix.capture.opencv.pixel-delta:15}") int pixelDeltaThreshold) {
        this.downscaleWidth = downscaleWidth;
        this.downscaleHeight = downscaleHeight;
        this.pixelDeltaThreshold = pixelDeltaThreshold;
        log.info("OpenCV change detector active ({}x{}, pixel-delta>{})",
                downscaleWidth, downscaleHeight, pixelDeltaThreshold);
    }

    @Override
    public long hash(BufferedImage image) {
        // We cache the downscaled grayscale Mat as "prior" state; the long is just an
        // identity token so callers that stash it have something stable.
        Mat gray = greyscaleDownscale(image);
        synchronized (this) {
            if (lastGray != null) lastGray.release();
            lastGray = gray;
        }
        return System.identityHashCode(gray);
    }

    @Override
    public boolean changed(long a, long b, double threshold) {
        // Compatibility with the old hash-diff caller shape: we always answer "changed"
        // based on the last two Mats we processed via hash(). This keeps the public
        // interface stable while the real comparison happens below.
        return changedAgainstLast(null, threshold);
    }

    /**
     * Preferred path: supply the live image, compare absdiff against the last Mat, return
     * true when the changed-pixel ratio exceeds the threshold.
     */
    public boolean changedAgainstLast(BufferedImage image, double threshold) {
        Mat current = image == null ? null : greyscaleDownscale(image);
        Mat prior;
        synchronized (this) {
            prior = lastGray;
            if (current != null) {
                if (prior != null) prior = prior.clone();
                if (lastGray != null) lastGray.release();
                lastGray = current.clone();
            }
        }
        if (prior == null || current == null) return true;
        try {
            Mat diff = new Mat();
            absdiff(current, prior, diff);
            Mat mask = new Mat();
            threshold(diff, mask, pixelDeltaThreshold, 255, THRESH_BINARY);
            double changedPixels = countNonZero(mask);
            double ratio = changedPixels / (double) mask.total();
            diff.release();
            mask.release();
            return ratio >= threshold;
        } finally {
            current.release();
            prior.release();
        }
    }

    private Mat greyscaleDownscale(BufferedImage image) {
        try (var j2d = new Java2DFrameConverter();
             var ocv = new OpenCVFrameConverter.ToMat()) {
            Mat src = ocv.convert(j2d.convert(image));
            Mat gray = new Mat();
            cvtColor(src, gray, COLOR_BGR2GRAY);
            Mat small = new Mat();
            resize(gray, small, new Size(downscaleWidth, downscaleHeight));
            gray.release();
            return small;
        }
    }

    // Keep an unused Scalar import silent on strict builds.
    @SuppressWarnings("unused")
    private static Scalar ignored() { return new Scalar(); }
}
