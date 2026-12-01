package com.wificaptive.archive.controller;

import com.wificaptive.archive.dto.ArchiveConfigDto;
import com.wificaptive.archive.dto.ArchiveRunResultDto;
import com.wificaptive.archive.dto.LogArchiveBatchDto;
import com.wificaptive.archive.dto.UpdateArchiveConfigRequest;
import com.wificaptive.archive.entity.LogArchiveBatch;
import com.wificaptive.archive.service.LogArchiveService;
import com.wificaptive.common.dto.ApiResponse;
import com.wificaptive.common.dto.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;

@RestController
@RequestMapping({"/api/v1/admin/archives", "/v1/admin/archives"})
public class LogArchiveController {

    private final LogArchiveService archiveService;

    public LogArchiveController(LogArchiveService archiveService) {
        this.archiveService = archiveService;
    }

    @GetMapping
    @PreAuthorize("@rbac.hasPermission('INCIDENTS', 'VIEW') or @rbac.hasPermission('SETTINGS', 'VIEW')")
    public ResponseEntity<ApiResponse<PageResponse<LogArchiveBatchDto>>> listArchives(
            @RequestParam(required = false) String archiveType,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<LogArchiveBatchDto> res = archiveService.searchBatches(
                archiveType,
                status,
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)))
        );
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(res)));
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("@rbac.hasPermission('INCIDENTS', 'VIEW') or @rbac.hasPermission('SETTINGS', 'VIEW')")
    public ResponseEntity<StreamingResponseBody> downloadArchive(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        LogArchiveBatch batch = archiveService.getBatchForDownload(id);
        String username = principal != null ? principal.getUsername() : "SYSTEM";
        InputStream inputStream = archiveService.openBatchDownloadStream(batch, username);

        String key = batch.getObjectKey();
        String filename = key.contains("/") ? key.substring(key.lastIndexOf('/') + 1) : key;

        StreamingResponseBody body = outputStream -> {
            try (InputStream is = inputStream) {
                is.transferTo(outputStream);
                outputStream.flush();
            }
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(body);
    }

    @GetMapping("/config")
    @PreAuthorize("@rbac.hasPermission('INCIDENTS', 'VIEW') or @rbac.hasPermission('SETTINGS', 'VIEW')")
    public ResponseEntity<ApiResponse<ArchiveConfigDto>> getArchiveConfig() {
        return ResponseEntity.ok(ApiResponse.ok(archiveService.getEffectiveConfig()));
    }

    @PutMapping("/config")
    @PreAuthorize("@rbac.hasPermission('SETTINGS', 'EDIT')")
    public ResponseEntity<ApiResponse<ArchiveConfigDto>> updateArchiveConfig(
            @Valid @RequestBody UpdateArchiveConfigRequest request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        String username = principal != null ? principal.getUsername() : "SYSTEM";
        ArchiveConfigDto updated = archiveService.updateConfig(request, username);
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật cấu hình nén & dọn lịch sử thành công", updated));
    }

    @DeleteMapping("/config/overrides")
    @PreAuthorize("@rbac.hasPermission('SETTINGS', 'EDIT')")
    public ResponseEntity<ApiResponse<ArchiveConfigDto>> resetArchiveConfigToEnv(
            @AuthenticationPrincipal UserDetails principal
    ) {
        String username = principal != null ? principal.getUsername() : "SYSTEM";
        ArchiveConfigDto reset = archiveService.resetConfigOverrides(username);
        return ResponseEntity.ok(ApiResponse.ok("Đã khôi phục cấu hình nén về mặc định ENV", reset));
    }

    @PostMapping("/run")
    @PreAuthorize("@rbac.hasPermission('SETTINGS', 'EDIT')")
    public ResponseEntity<ApiResponse<ArchiveRunResultDto>> runArchiveNow(
            @RequestParam(defaultValue = "ALL") String archiveType,
            @RequestParam(required = false) Integer hotDaysOverride,
            @AuthenticationPrincipal UserDetails principal
    ) {
        String username = principal != null ? principal.getUsername() : "ADMIN_MANUAL";
        ArchiveRunResultDto result = archiveService.runArchiveCycle(archiveType, hotDaysOverride, username, true);
        return ResponseEntity.ok(ApiResponse.ok(result.summaryMessage(), result));
    }
}
