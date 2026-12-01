package com.wificaptive.upload.service;

import com.wificaptive.common.exception.BadRequestException;
import com.wificaptive.upload.config.MinioProperties;
import com.wificaptive.upload.dto.ArchiveObjectRef;
import com.wificaptive.upload.service.impl.StorageServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StorageServiceArchiveTest {

    private StorageServiceImpl storageService;
    private Path tempBaseDir;

    @BeforeEach
    void setUp() throws Exception {
        MinioProperties props = new MinioProperties();
        props.setEnabled(false);
        storageService = new StorageServiceImpl(props, null);
        tempBaseDir = Files.createTempDirectory("wifi-archive-test-");
        ReflectionTestUtils.setField(storageService, "baseUploadDir", tempBaseDir.toString());
    }

    @Test
    void testStoreOpenAndDeleteArchiveLocalFallback() throws Exception {
        Path srcZip = Files.createTempFile("sample_", ".zip");
        Files.writeString(srcZip, "ZIP_PAYLOAD_TEST", StandardCharsets.UTF_8);

        try {
            ArchiveObjectRef ref = storageService.storeArchiveFile(
                    srcZip,
                    "archives/access-logs/2026/11/test.zip",
                    "application/zip"
            );
            assertEquals("LOCAL", ref.storageType());
            assertEquals("archives/access-logs/2026/11/test.zip", ref.objectKey());
            assertTrue(ref.sizeBytes() > 0);

            try (InputStream is = storageService.openArchiveStream(ref.storageType(), ref.bucketName(), ref.objectKey())) {
                String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                assertEquals("ZIP_PAYLOAD_TEST", content);
            }

            assertTrue(storageService.deleteArchiveObject(ref.storageType(), ref.bucketName(), ref.objectKey()));
            assertThrows(BadRequestException.class,
                    () -> storageService.openArchiveStream(ref.storageType(), ref.bucketName(), ref.objectKey()));
        } finally {
            Files.deleteIfExists(srcZip);
            Files.walk(tempBaseDir)
                    .sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                    });
        }
    }

    @Test
    void testRejectsPathTraversalInArchiveKey() throws Exception {
        Path srcZip = Files.createTempFile("sample_", ".zip");
        try {
            assertThrows(BadRequestException.class,
                    () -> storageService.storeArchiveFile(srcZip, "../../etc/passwd.zip", "application/zip"));
        } finally {
            Files.deleteIfExists(srcZip);
        }
    }
}
