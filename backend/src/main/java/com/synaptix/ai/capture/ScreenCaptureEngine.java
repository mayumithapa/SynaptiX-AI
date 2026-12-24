package com.synaptix.ai.capture;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Captures the primary display at a fixed interval and feeds the FrameBuffer.
 *
 * Runs on a single-threaded scheduled executor (see ConcurrencyConfig). AWT Robot is
 * a native blocking call; we do not want it on a virtual-thread carrier or on the
 * reactive event loop.
 *
 * Only publishes when the ScreenChangeDetector judges the frame materially different.
 * Identical frames still count against "captured" but do not increment screenVersion,
 * so they will not trigger inference.
 */
@Component
public class ScreenCaptureEngine {

    private static final Logger log = LoggerFactory.getLogger(ScreenCaptureEngine.class);

    private final FrameBuffer buffer;
    private final ScreenChangeDetector detector;
    private final ScheduledExecutorService captureExecutor;

    private final int targetFps;
    private final double changeThreshold;
    private final float jpegQuality;

    private final AtomicLong frameId = new AtomicLong();
    private final AtomicLong screenVersion = new AtomicLong();
    private volatile long lastHash = 0L;
    private volatile boolean running = false;
    private Robot robot;
    private ScheduledFuture<?> task;

    public ScreenCaptureEngine(FrameBuffer buffer,
                               ScreenChangeDetector detector,
                               @Qualifier("captureExecutor") ScheduledExecutorService captureExecutor,
                               @Value("${synaptix.capture.target-fps:30}") int targetFps,
                               @Value("${synaptix.capture.change-threshold:0.015}") double changeThreshold,
                               @Value("${synaptix.capture.jpeg-quality:0.6}") float jpegQuality) {
        this.buffer = buffer;
        this.detector = detector;
        this.captureExecutor = captureExecutor;
        this.targetFps = targetFps;
        this.changeThreshold = changeThreshold;
        this.jpegQuality = jpegQuality;
    }

    @PostConstruct
    public void start() {
        if (GraphicsEnvironment.isHeadless()) {
            log.warn("Headless environment — screen capture disabled");
            return;
        }
        try {
            this.robot = new Robot();
        } catch (AWTException e) {
            log.error("Failed to initialise Robot — screen capture disabled", e);
            return;
        }
        long periodNanos = TimeUnit.SECONDS.toNanos(1) / Math.max(1, targetFps);
        this.running = true;
        this.task = captureExecutor.scheduleAtFixedRate(
                this::captureOnce, 0, periodNanos, TimeUnit.NANOSECONDS);
        log.info("Screen capture started: {} fps, threshold={}", targetFps, changeThreshold);
    }

    @PreDestroy
    public void stop() {
        running = false;
        if (task != null) task.cancel(false);
    }

    public long currentScreenVersion() {
        return screenVersion.get();
    }

    private void captureOnce() {
        if (!running) return;
        try {
            Rectangle bounds = new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
            BufferedImage shot = robot.createScreenCapture(bounds);
            long hash = detector.hash(shot);
            long id = frameId.incrementAndGet();
            boolean meaningful = lastHash == 0L || detector.changed(lastHash, hash, changeThreshold);
            long version = meaningful ? screenVersion.incrementAndGet() : screenVersion.get();
            if (!meaningful) {
                // No material change — skip JPEG encode + publish. Pure win.
                return;
            }
            lastHash = hash;
            byte[] jpeg = encodeJpeg(shot, jpegQuality);
            buffer.publish(new Frame(id, version, Instant.now(), shot.getWidth(), shot.getHeight(), jpeg, hash));
        } catch (Exception e) {
            log.warn("capture iteration failed", e);
        }
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) throws Exception {
        // Robot gives TYPE_INT_RGB; ImageIO's JPEG writer handles it directly.
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            ImageWriteParam params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(quality);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 16);
            try (var out = new MemoryCacheImageOutputStream(bytes)) {
                writer.setOutput(out);
                writer.write(null, new IIOImage(image, null, null), params);
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }
}
