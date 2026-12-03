package com.wificaptive.settings.service;

import com.wificaptive.audit.entity.AuditAction;
import com.wificaptive.audit.service.AuditService;
import com.wificaptive.common.exception.ResourceNotFoundException;
import com.wificaptive.settings.dto.SystemSettingDto;
import com.wificaptive.settings.dto.UpdateSystemSettingRequest;
import com.wificaptive.settings.entity.SystemSetting;
import com.wificaptive.settings.repository.SystemSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SystemSettingService {

    private final SystemSettingRepository repository;
    private final AuditService auditService;
    private volatile List<SystemSettingDto> allSettingsCache;
    private final Map<String, SystemSettingDto> settingByKeyCache = new ConcurrentHashMap<>();

    public SystemSettingService(SystemSettingRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    public List<SystemSettingDto> getAllSettings() {
        List<SystemSettingDto> cached = allSettingsCache;
        if (cached != null) {
            return cached;
        }
        List<SystemSettingDto> loaded = repository.findAll().stream()
                .map(SystemSettingDto::from)
                .toList();
        allSettingsCache = loaded;
        loaded.forEach(dto -> {
            if (dto.getSettingKey() != null) {
                settingByKeyCache.put(dto.getSettingKey(), dto);
            }
        });
        return loaded;
    }

    public SystemSettingDto getSettingByKey(String key) {
        if (key != null) {
            SystemSettingDto cached = settingByKeyCache.get(key);
            if (cached != null) {
                return cached;
            }
        }
        SystemSetting setting = repository.findBySettingKey(key)
                .orElseThrow(() -> new ResourceNotFoundException("SystemSetting", "key", key));
        SystemSettingDto dto = SystemSettingDto.from(setting);
        if (key != null) {
            settingByKeyCache.put(key, dto);
        }
        return dto;
    }

    @Transactional
    public SystemSettingDto updateSetting(String key, UpdateSystemSettingRequest request, String currentUsername) {
        SystemSetting setting = repository.findBySettingKey(key)
                .orElseGet(() -> {
                    SystemSetting newSetting = new SystemSetting();
                    newSetting.setSettingKey(key);
                    newSetting.setCategory("GENERAL");
                    return newSetting;
                });

        String oldValue = setting.getSettingValue() != null ? setting.getSettingValue() : "";
        setting.setSettingValue(request.getSettingValue());
        if (request.getDescription() != null) {
            setting.setDescription(request.getDescription());
        }
        setting.setUpdatedAt(Instant.now());

        SystemSetting saved = repository.save(setting);
        SystemSettingDto savedDto = SystemSettingDto.from(saved);
        allSettingsCache = null;
        if (savedDto.getSettingKey() != null) {
            settingByKeyCache.put(savedDto.getSettingKey(), savedDto);
        }

        auditService.recordEvent(
                AuditAction.SYSTEM_SETTING_UPDATE,
                currentUsername,
                "SYSTEM",
                "SYSTEM_SETTING",
                saved.getId() != null ? saved.getId().toString() : "",
                "Cập nhật tham số hệ thống: " + key + " từ [" + oldValue + "] sang [" + saved.getSettingValue() + "]"
        );

        return savedDto;
    }
}

