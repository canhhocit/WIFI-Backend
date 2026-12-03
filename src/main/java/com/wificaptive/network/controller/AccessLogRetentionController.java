package com.wificaptive.network.controller;
import java.util.UUID;

import com.wificaptive.common.dto.ApiResponse;
import com.wificaptive.common.dto.PageResponse;
import com.wificaptive.network.dto.AccessLogRetentionDto;
import com.wificaptive.network.dto.OpenSearchStatusDto;
import com.wificaptive.network.dto.OpenSearchSyncResultDto;
import com.wificaptive.network.service.AccessLogRetentionService;
import com.wificaptive.network.service.OpenSearchLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping({"/api/v1/admin/access-logs", "/v1/admin/access-logs"})
@PreAuthorize("@rbac.hasPermission('INCIDENTS', 'VIEW')")
public class AccessLogRetentionController {

    private final AccessLogRetentionService retentionService;

    @Autowired(required = false)
    private OpenSearchLogService openSearchLogService;

    public AccessLogRetentionController(AccessLogRetentionService retentionService) {
        this.retentionService = retentionService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<AccessLogRetentionDto>>> searchLogs(
            @RequestParam(required = false) String clientMac,
            @RequestParam(required = false) UUID locationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
            @RequestParam(defaultValue = "AUTO") String source,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<AccessLogRetentionDto> results = retentionService.searchLogs(
                clientMac,
                locationId,
                startDate,
                endDate,
                PageRequest.of(page, size, Sort.by("authenticatedAt").descending()),
                source
        );
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(results)));
    }

    @GetMapping("/opensearch/status")
    public ResponseEntity<ApiResponse<OpenSearchStatusDto>> getOpenSearchStatus() {
        if (openSearchLogService == null) {
            return ResponseEntity.ok(ApiResponse.ok(new OpenSearchStatusDto(
                    false, false, "", "wifi-access-logs", "DISABLED", 0L, 365, "OpenSearch service chưa khởi tạo")));
        }
        return ResponseEntity.ok(ApiResponse.ok(openSearchLogService.getStatus()));
    }

    @PostMapping("/opensearch/sync")
    @PreAuthorize("@rbac.hasPermission('SETTINGS', 'EDIT')")
    public ResponseEntity<ApiResponse<OpenSearchSyncResultDto>> syncAllHotLogsToOpenSearch() {
        if (openSearchLogService == null) {
            return ResponseEntity.ok(ApiResponse.ok(new OpenSearchSyncResultDto(
                    false, 0L, 0L, "OpenSearch chưa được bật")));
        }
        OpenSearchSyncResultDto res = openSearchLogService.syncAllHotLogs(500);
        return ResponseEntity.ok(ApiResponse.ok(res.message(), res));
    }
}

