// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.apache.http.entity.mime.HttpMultipartMode;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static io.restassured.RestAssured.given;

/** Files a test sends: a picture or a PDF of the size it needs, each unique, so no two tests send the same bytes (UC-021). */
public final class Files {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};

    private Files() {
    }

    /** The project file kept under src/test/resources/projectfiles as name, every line ending a bare line feed however the checkout ended it. */
    public static @NotNull String kept(final @NotNull String name) {
        try (final InputStream kept = Files.class.getResourceAsStream("/projectfiles/" + name + ".json")) {
            if (kept == null) {
                throw new AssertionError("no project file " + name);
            }
            return new String(kept.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (final IOException reading) {
            throw new UncheckedIOException(reading);
        }
    }

    /** A PNG of size bytes: its signature, then random bytes. */
    public static byte @NotNull [] png(final int size) {
        final byte[] file = new byte[size];
        ThreadLocalRandom.current().nextBytes(file);
        System.arraycopy(PNG, 0, file, 0, PNG.length);
        return file;
    }

    /** A PDF of at least size bytes: its header, a comment as long as it needs, and its end. */
    public static byte @NotNull [] pdf(final int size) {
        final byte[] padding = new byte[Math.max(0, size - 64)];
        Arrays.fill(padding, (byte) 'x');
        return ("%PDF-1.4\n%" + ThreadLocalRandom.current().nextLong() + " " + new String(padding, StandardCharsets.US_ASCII) + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Deletes the PNG attachmentId the server keeps for projectId, as a disk that lost it would: under REDIX_ATTACHMENTS_FOLDER, the server's
     * REDIX_Attachments__Folder.
     */
    public static void lose(final @NotNull String projectId, final @NotNull String attachmentId) {
        final @NotNull File kept = Path.of(System.getenv().getOrDefault("REDIX_ATTACHMENTS_FOLDER", "attachments"), projectId, attachmentId + ".png").toFile();
        if (!kept.delete()) {
            throw new AssertionError("no kept file " + kept);
        }
    }

    /** The files of a ZIP, in its order, each by its name in the ZIP. */
    public static @NotNull Map<String, byte[]> unzipped(final byte @NotNull [] zip) {
        final @NotNull Map<String, byte[]> files = new LinkedHashMap<>();
        try (final ZipInputStream reading = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry file = reading.getNextEntry(); file != null; file = reading.getNextEntry()) {
                files.put(file.getName(), reading.readAllBytes());
            }
        } catch (final IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return files;
    }

    /** Sends a file as the multipart file of an upload to path, named name in UTF-8 as a phone or a browser names it, and said to be of type. */
    public static @NotNull Response upload(final @NotNull RequestSpecification as, final @NotNull String path, final @NotNull String name, final byte @NotNull [] file, final @NotNull String type) {
        return given(as).config(RestAssuredConfig.config().httpClient(HttpClientConfig.httpClientConfig().httpMultipartMode(HttpMultipartMode.RFC6532))).contentType("multipart/form-data")
                .multiPart("file", name, file, type).post(path);
    }
}
