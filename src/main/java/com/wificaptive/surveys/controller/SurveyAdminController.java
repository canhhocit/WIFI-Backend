package com.wificaptive.surveys.controller;
import java.util.UUID;

import com.wificaptive.common.dto.ApiResponse;
import com.wificaptive.common.dto.PageResponse;
import com.wificaptive.surveys.dto.SurveyAnalyticsDto;
import com.wificaptive.surveys.dto.SurveyDto;
import com.wificaptive.surveys.dto.SurveyResponseDto;
import com.wificaptive.surveys.service.SurveyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/surveys")
@PreAuthorize("@rbac.hasPermission('CAMPAIGNS', 'VIEW')")
public class SurveyAdminController {

    private final SurveyService surveyService;

    public SurveyAdminController(SurveyService surveyService) {
        this.surveyService = surveyService;
    }

    @GetMapping
    public ApiResponse<PageResponse<SurveyDto>> getSurveys(
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.ok(surveyService.getSurveys(active, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<SurveyDto> getSurveyById(@PathVariable("id") UUID id) {
        return ApiResponse.ok(surveyService.getSurveyWithDetails(id));
    }

    @PostMapping
    @PreAuthorize("@rbac.hasPermission('CAMPAIGNS', 'CREATE')")
    public ApiResponse<SurveyDto> createSurvey(@Valid @RequestBody SurveyDto dto) {
        return ApiResponse.ok("Tạo bài khảo sát thành công", surveyService.createSurvey(dto));
    }

    @GetMapping("/{id}/responses")
    public ApiResponse<PageResponse<SurveyResponseDto>> getSurveyResponses(
            @PathVariable("id") UUID id,
            @RequestParam(required = false) UUID locationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(surveyService.getResponses(id, locationId, page, size));
    }

    @GetMapping("/{id}/analytics")
    public ApiResponse<SurveyAnalyticsDto> getSurveyAnalytics(@PathVariable("id") UUID id) {
        return ApiResponse.ok(surveyService.getSurveyAnalytics(id));
    }

    @PatchMapping("/{id}/toggle")
    @PreAuthorize("@rbac.hasPermission('CAMPAIGNS', 'EDIT')")
    public ApiResponse<SurveyDto> toggleSurvey(@PathVariable("id") UUID id) {
        return ApiResponse.ok("Chuyển trạng thái khảo sát thành công", surveyService.toggleSurvey(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@rbac.hasPermission('CAMPAIGNS', 'DELETE')")
    public ApiResponse<Void> deleteSurvey(@PathVariable("id") UUID id) {
        surveyService.deleteSurvey(id);
        return ApiResponse.ok("Xóa bài khảo sát thành công", null);
    }

    @GetMapping("/{id}/export/excel")
    public ResponseEntity<byte[]> exportResponsesExcel(@PathVariable("id") UUID id) {
        byte[] excelBytes = surveyService.exportResponsesExcel(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Bao_cao_khao_sat_" + id + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(excelBytes);
    }

    @GetMapping("/{id}/export/csv")
    public ResponseEntity<byte[]> exportResponsesCsv(@PathVariable("id") UUID id) {
        String csv = surveyService.exportResponsesCsv(id);
        byte[] csvBytes = ("\uFEFF" + csv).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Ket_qua_khao_sat_" + id + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csvBytes);
    }
}

