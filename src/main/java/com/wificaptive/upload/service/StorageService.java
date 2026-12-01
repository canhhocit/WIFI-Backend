package com.wificaptive.upload.service;

import com.wificaptive.upload.dto.ArchiveObjectRef;
import com.wificaptive.upload.dto.UploadResponseDto;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Path;

public interface StorageService {

    /**
     * Tải lên và lưu trữ tệp (hình ảnh, tài liệu số, media) vào hệ thống lưu trữ (MinIO hoặc Local).
     *
     * @param file Tệp tin cần tải lên
     * @param category Thư mục phân loại (banners, media, documents,...)
     * @return Thông tin tệp đã lưu kèm URL truy cập trực tiếp
     */
    UploadResponseDto store(MultipartFile file, String category);

    /**
     * Tải lên tệp nén lưu trữ lịch sử (.zip) lên MinIO (hoặc thư mục cục bộ khi MinIO tắt).
     */
    ArchiveObjectRef storeArchiveFile(Path archiveFile, String objectKey, String contentType);

    /**
     * Mở luồng đọc tệp nén lưu trữ lịch sử từ MinIO hoặc thư mục cục bộ.
     */
    InputStream openArchiveStream(String storageType, String bucketName, String objectKey);

    /**
     * Xóa tệp nén lưu trữ lịch sử khỏi MinIO hoặc thư mục cục bộ khi quá hạn bảo lưu.
     */
    boolean deleteArchiveObject(String storageType, String bucketName, String objectKey);

    /**
     * Xóa tệp khỏi hệ thống lưu trữ.
     *
     * @param fileUrl URL của tệp cần xóa
     * @return true nếu xóa thành công
     */
    boolean delete(String fileUrl);

    /**
     * Kiểm tra MinIO có đang được kích hoạt và hoạt động hay không.
     */
    boolean isMinioActive();
}
