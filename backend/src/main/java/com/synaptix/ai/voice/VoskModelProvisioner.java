package com.synaptix.ai.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads and extracts a Vosk model to ~/.synaptix/vosk/<name>/ on first use.
 *
 * Default model: vosk-model-small-en-us-0.15 (~40 MB). Suitable for short English commands.
 * Tiny foot-print, runs on CPU, no GPU needed.
 */
public final class VoskModelProvisioner {

    private static final Logger log = LoggerFactory.getLogger(VoskModelProvisioner.class);

    private final String modelName;
    private final String downloadUrl;
    private final Path baseDir;

    public VoskModelProvisioner(String modelName, String downloadUrl) {
        this.modelName = modelName;
        this.downloadUrl = downloadUrl;
        this.baseDir = Path.of(System.getProperty("user.home"), ".synaptix", "vosk");
    }

    /** Returns the on-disk path to the ready-to-use model folder, downloading if needed. */
    public Path ensureAvailable() throws IOException {
        Path target = baseDir.resolve(modelName);
        Path marker = target.resolve("conf").resolve("model.conf");
        if (Files.exists(marker)) {
            log.info("Vosk model present: {}", target);
            return target;
        }
        Files.createDirectories(baseDir);
        Path tmpZip = baseDir.resolve(modelName + ".zip.part");
        log.info("Downloading Vosk model ({}): {}", modelName, downloadUrl);
        URLConnection conn = new URL(downloadUrl).openConnection();
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(600_000);
        try (var in = new BufferedInputStream(conn.getInputStream())) {
            Files.copy(in, tmpZip, StandardCopyOption.REPLACE_EXISTING);
        }
        log.info("Extracting Vosk model to {}", baseDir);
        try (var zin = new ZipInputStream(Files.newInputStream(tmpZip))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                Path out = baseDir.resolve(entry.getName()).normalize();
                if (!out.startsWith(baseDir)) throw new IOException("zip traversal blocked: " + entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(zin, out, StandardCopyOption.REPLACE_EXISTING);
                }
                zin.closeEntry();
            }
        }
        Files.deleteIfExists(tmpZip);
        if (!Files.exists(marker)) {
            throw new IOException("Vosk extraction did not produce expected model marker at " + marker);
        }
        log.info("Vosk model ready: {}", target);
        return target;
    }
}
