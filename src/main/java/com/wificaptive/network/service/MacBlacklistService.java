package com.wificaptive.network.service;
import java.util.UUID;

import com.wificaptive.common.exception.ResourceNotFoundException;
import com.wificaptive.network.dto.CreateBlacklistRequest;
import com.wificaptive.network.dto.MacBlacklistDto;
import com.wificaptive.network.entity.MacBlacklist;
import com.wificaptive.network.repository.MacBlacklistRepository;
import com.wificaptive.sessions.service.GuestSessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class MacBlacklistService {

    private static final Logger log = LoggerFactory.getLogger(MacBlacklistService.class);
    private static final long BLACKLIST_CACHE_TTL_SECONDS = 60L;
    private static final int MAX_BLACKLIST_CACHE_SIZE = 50_000;

    private record CachedBlacklistStatus(boolean blacklisted, Instant expiresAt) {}

    private final MacBlacklistRepository blacklistRepository;
    private final GuestSessionService guestSessionService;
    private final Map<String, CachedBlacklistStatus> blacklistCache = new ConcurrentHashMap<>();

    public MacBlacklistService(MacBlacklistRepository blacklistRepository) {
        this(blacklistRepository, null);
    }

    @Autowired
    public MacBlacklistService(
            MacBlacklistRepository blacklistRepository,
            @Autowired(required = false) GuestSessionService guestSessionService) {
        this.blacklistRepository = blacklistRepository;
        this.guestSessionService = guestSessionService;
    }

    public boolean isBlacklisted(String macAddress) {
        if (macAddress == null || macAddress.isBlank()) {
            return false;
        }
        String trimmed = macAddress.trim();
        String cacheKey = trimmed.toUpperCase();
        Instant now = Instant.now();
        CachedBlacklistStatus cached = blacklistCache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.blacklisted();
        }
        boolean blacklisted = blacklistRepository.existsByMacAddressIgnoreCaseAndActiveTrue(trimmed);
        if (blacklistCache.size() >= MAX_BLACKLIST_CACHE_SIZE) {
            blacklistCache.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
            if (blacklistCache.size() >= MAX_BLACKLIST_CACHE_SIZE) {
                blacklistCache.clear();
            }
        }
        blacklistCache.put(cacheKey, new CachedBlacklistStatus(blacklisted, now.plusSeconds(BLACKLIST_CACHE_TTL_SECONDS)));
        return blacklisted;
    }

    @Transactional(readOnly = true)
    public Page<MacBlacklistDto> getBlacklist(Boolean active, Pageable pageable) {
        Page<MacBlacklist> page = (active != null)
                ? blacklistRepository.findByActive(active, pageable)
                : blacklistRepository.findAll(pageable);
        return page.map(MacBlacklistDto::fromEntity);
    }

    @Transactional
    public MacBlacklistDto addToBlacklist(CreateBlacklistRequest req, String adminUsername) {
        String normalizedMac = req.macAddress().trim().toUpperCase();
        Optional<MacBlacklist> existing = blacklistRepository.findByMacAddressIgnoreCase(normalizedMac);

        MacBlacklist entry;
        if (existing.isPresent()) {
            entry = existing.get();
            entry.setActive(true);
            entry.setReason(req.reason());
            entry.setBlockedBy(adminUsername != null ? adminUsername : "system");
            entry.setBlockedAt(Instant.now());
        } else {
            entry = new MacBlacklist();
            entry.setMacAddress(normalizedMac);
            entry.setReason(req.reason());
            entry.setBlockedBy(adminUsername != null ? adminUsername : "system");
            entry.setBlockedAt(Instant.now());
            entry.setActive(true);
        }

        log.warn("Device MAC {} added to blacklist by {}. Reason: {}", normalizedMac, adminUsername, req.reason());
        MacBlacklist saved = blacklistRepository.save(entry);
        blacklistCache.put(normalizedMac, new CachedBlacklistStatus(true, Instant.now().plusSeconds(BLACKLIST_CACHE_TTL_SECONDS)));
        if (guestSessionService != null) {
            guestSessionService.enforceHardwareMacBlock(
                    normalizedMac,
                    adminUsername,
                    "Danh sách đen MAC: " + (req.reason() != null ? req.reason() : "Bị chặn bởi quản trị viên")
            );
        }
        return MacBlacklistDto.fromEntity(saved);
    }

    @Transactional
    public MacBlacklistDto unblock(UUID id) {
        MacBlacklist entry = blacklistRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MacBlacklist", "id", id));
        entry.setActive(false);
        log.info("Device MAC {} unblocked", entry.getMacAddress());
        MacBlacklist saved = blacklistRepository.save(entry);
        if (entry.getMacAddress() != null) {
            blacklistCache.remove(entry.getMacAddress().trim().toUpperCase());
        }
        if (guestSessionService != null) {
            guestSessionService.releaseHardwareMacBlock(entry.getMacAddress());
        }
        return MacBlacklistDto.fromEntity(saved);
    }
}

