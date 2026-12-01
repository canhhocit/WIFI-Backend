package com.wificaptive.upload.dto;

public record ArchiveObjectRef(
        String storageType,
        String bucketName,
        String objectKey,
        long sizeBytes
) {
}
