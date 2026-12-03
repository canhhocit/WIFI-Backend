package com.wificaptive.network;

import java.util.UUID;

import com.wificaptive.network.dto.CreateBlacklistRequest;
import com.wificaptive.network.dto.MacBlacklistDto;
import com.wificaptive.network.entity.MacBlacklist;
import com.wificaptive.network.repository.MacBlacklistRepository;
import com.wificaptive.network.service.MacBlacklistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MacBlacklistServiceTest {

    @Mock
    private MacBlacklistRepository blacklistRepository;

    private MacBlacklistService blacklistService;

    @BeforeEach
    void setUp() {
        blacklistService = new MacBlacklistService(blacklistRepository);
    }

    @Test
    void testIsBlacklisted() {
        when(blacklistRepository.existsByMacAddressIgnoreCaseAndActiveTrue("AA:BB:CC:DD:EE:FF"))
                .thenReturn(true);
        when(blacklistRepository.existsByMacAddressIgnoreCaseAndActiveTrue("11:22:33:44:55:66"))
                .thenReturn(false);

        assertTrue(blacklistService.isBlacklisted("AA:BB:CC:DD:EE:FF"));
        assertFalse(blacklistService.isBlacklisted("11:22:33:44:55:66"));
        assertFalse(blacklistService.isBlacklisted(null));
    }

    @Test
    void testAddToBlacklistAndUnblock() {
        CreateBlacklistRequest req = new CreateBlacklistRequest(
                "AA:BB:CC:DD:EE:FF",
                "Spamming authentication attempts"
        );

        when(blacklistRepository.findByMacAddressIgnoreCase("AA:BB:CC:DD:EE:FF"))
                .thenReturn(Optional.empty());

        MacBlacklist saved = new MacBlacklist();
        saved.setId(UUID.fromString("00000000-0000-0000-0000-000000000010"));
        saved.setMacAddress("AA:BB:CC:DD:EE:FF");
        saved.setReason(req.reason());
        saved.setBlockedBy("security_admin");
        saved.setActive(true);

        when(blacklistRepository.save(any(MacBlacklist.class))).thenReturn(saved);

        MacBlacklistDto result = blacklistService.addToBlacklist(req, "security_admin");
        assertNotNull(result);
        assertEquals("AA:BB:CC:DD:EE:FF", result.macAddress());
        assertTrue(result.active());

        when(blacklistRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000010"))).thenReturn(Optional.of(saved));

        MacBlacklistDto unblocked = blacklistService.unblock(UUID.fromString("00000000-0000-0000-0000-000000000010"));
        assertFalse(unblocked.active());
    }

    @Test
    void testBlacklistSyncsHardwareBlockAndUnblock() {
        var guestSessionService = mock(com.wificaptive.sessions.service.GuestSessionService.class);
        MacBlacklistService syncService = new MacBlacklistService(blacklistRepository, guestSessionService);

        CreateBlacklistRequest req = new CreateBlacklistRequest("AA:BB:CC:DD:EE:FF", "Abuse");
        when(blacklistRepository.findByMacAddressIgnoreCase("AA:BB:CC:DD:EE:FF")).thenReturn(Optional.empty());

        MacBlacklist saved = new MacBlacklist();
        saved.setId(UUID.fromString("00000000-0000-0000-0000-000000000020"));
        saved.setMacAddress("AA:BB:CC:DD:EE:FF");
        saved.setReason("Abuse");
        saved.setActive(true);
        when(blacklistRepository.save(any(MacBlacklist.class))).thenReturn(saved);
        when(blacklistRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000020"))).thenReturn(Optional.of(saved));

        syncService.addToBlacklist(req, "security_admin");
        verify(guestSessionService).enforceHardwareMacBlock("AA:BB:CC:DD:EE:FF", "security_admin", "Danh sách đen MAC: Abuse");

        syncService.unblock(UUID.fromString("00000000-0000-0000-0000-000000000020"));
        verify(guestSessionService).releaseHardwareMacBlock("AA:BB:CC:DD:EE:FF");
    }
}

