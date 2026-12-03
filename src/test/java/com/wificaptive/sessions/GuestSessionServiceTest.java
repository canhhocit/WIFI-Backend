package com.wificaptive.sessions;

import java.util.UUID;

import com.wificaptive.audit.service.AuditService;
import com.wificaptive.common.exception.BadRequestException;
import com.wificaptive.gateway.adapter.GatewayAdapter;
import com.wificaptive.gateway.dto.GatewayRevokeResult;
import com.wificaptive.sessions.dto.GuestSessionDto;
import com.wificaptive.sessions.entity.GuestSession;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import com.wificaptive.sessions.service.GuestSessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GuestSessionServiceTest {

    @Mock
    private GuestSessionRepository sessionRepository;

    @Mock
    private GatewayAdapter gatewayAdapter;

    @Mock
    private AuditService auditService;

    @Mock
    private com.wificaptive.network.service.AccessLogRetentionService accessLogRetentionService;

    private GuestSessionService sessionService;

    @BeforeEach
    void setUp() {
        sessionService = new GuestSessionService(sessionRepository, gatewayAdapter, auditService, accessLogRetentionService);
    }

    @Test
    void testRevokeSession_Success() {
        GuestSession session = new GuestSession();
        session.setId(UUID.fromString("00000000-0000-0000-0000-000000000010"));
        session.setSessionToken("sess_abc");
        session.setMacAddress("00:aa:bb:cc:dd:ee");
        session.setIpAddress("192.168.1.55");
        session.setGatewayReference("MOCK-REF-10");
        session.setStatus(SessionStatus.AUTHORIZED);

        when(sessionRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000010"))).thenReturn(Optional.of(session));
        when(gatewayAdapter.revokeSession(UUID.fromString("00000000-0000-0000-0000-000000000010"), "00:aa:bb:cc:dd:ee", "192.168.1.55", "MOCK-REF-10"))
                .thenReturn(GatewayRevokeResult.success(true, "Revoked", 5));
        when(sessionRepository.save(any(GuestSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        GuestSessionDto result = sessionService.revokeSession(UUID.fromString("00000000-0000-0000-0000-000000000010"), "Violation of terms", "admin");

        assertNotNull(result);
        assertEquals(SessionStatus.REVOKED, result.getStatus());
        assertEquals("Violation of terms", result.getRevokeReason());
        assertEquals("admin", result.getRevokedBy());

        verify(gatewayAdapter).revokeSession(UUID.fromString("00000000-0000-0000-0000-000000000010"), "00:aa:bb:cc:dd:ee", "192.168.1.55", "MOCK-REF-10");
    }

    @Test
    void testRevokeSession_AlreadyRevoked_ThrowsBadRequest() {
        GuestSession session = new GuestSession();
        session.setId(UUID.fromString("00000000-0000-0000-0000-000000000011"));
        session.setStatus(SessionStatus.REVOKED);

        when(sessionRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000011"))).thenReturn(Optional.of(session));

        assertThrows(BadRequestException.class, () ->
                sessionService.revokeSession(UUID.fromString("00000000-0000-0000-0000-000000000011"), "Double revoke attempt", "admin"));

        verifyNoInteractions(gatewayAdapter);
    }

    @Test
    void testCheckAndExpireSessions_PassivatesExpiredSessions() {
        GuestSession session1 = new GuestSession();
        session1.setId(UUID.fromString("00000000-0000-0000-0000-000000000021"));
        session1.setMacAddress("00:11:22:33:44:01");
        session1.setStatus(SessionStatus.AUTHORIZED);
        session1.setExpiresAt(Instant.now().minusSeconds(100));

        GuestSession session2 = new GuestSession();
        session2.setId(UUID.fromString("00000000-0000-0000-0000-000000000022"));
        session2.setMacAddress("00:11:22:33:44:02");
        session2.setStatus(SessionStatus.AUTHORIZED);
        session2.setExpiresAt(Instant.now().minusSeconds(200));

        when(sessionRepository.findSessionsToPassivate(eq(SessionStatus.AUTHORIZED), any(Instant.class)))
                .thenReturn(List.of(session1, session2));

        when(gatewayAdapter.revokeSession(any(), any(), any(), any()))
                .thenReturn(GatewayRevokeResult.success(true, "Rule removed", 5));

        int expiredCount = sessionService.checkAndExpireSessions();

        assertEquals(2, expiredCount);
        assertEquals(SessionStatus.EXPIRED, session1.getStatus());
        assertEquals(SessionStatus.EXPIRED, session2.getStatus());

        verify(sessionRepository).saveAll(any());
    }

    @Test
    void testSyncActiveSessionsWithCloud_UpdatesTrafficAndExpiresDisconnectedOrMissingClients() {
        com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter cloudAdapter =
                mock(com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter.class);
        com.wificaptive.devices.mesh.MeshApMonitorService meshMonitor =
                mock(com.wificaptive.devices.mesh.MeshApMonitorService.class);

        GuestSessionService cloudSyncService = new GuestSessionService(
                sessionRepository, gatewayAdapter, auditService, accessLogRetentionService,
                cloudAdapter, meshMonitor, 15, 3);

        Instant now = Instant.now();

        // 1. Phiên thật đang online trên GWN Cloud -> phải giữ AUTHORIZED và cập nhật lưu lượng + hostname
        GuestSession onlineSession = new GuestSession();
        onlineSession.setId(UUID.fromString("00000000-0000-0000-0000-000000000066"));
        onlineSession.setMacAddress("a0-51-0b-30-8c-98");
        onlineSession.setGuestName("Guest User");
        onlineSession.setStatus(SessionStatus.AUTHORIZED);
        onlineSession.setAuthorizedAt(now.minusSeconds(1800));
        onlineSession.setExpiresAt(now.plusSeconds(5400));

        // 2. Phiên test giả không tồn tại trên Cloud (40001) quá grace period -> phải EXPIRED
        GuestSession ghostSession = new GuestSession();
        ghostSession.setId(UUID.fromString("00000000-0000-0000-0000-000000000065"));
        ghostSession.setMacAddress("02:4b:e0:42:62:48");
        ghostSession.setStatus(SessionStatus.AUTHORIZED);
        ghostSession.setAuthorizedAt(now.minusSeconds(1800));
        ghostSession.setExpiresAt(now.plusSeconds(5400));

        // 3. Phiên đã rời mạng quá 15 phút (idle 40 phút) -> phải EXPIRED
        GuestSession idleSession = new GuestSession();
        idleSession.setId(UUID.fromString("00000000-0000-0000-0000-000000000064"));
        idleSession.setMacAddress("5a-8a-27-70-52-15");
        idleSession.setStatus(SessionStatus.AUTHORIZED);
        idleSession.setAuthorizedAt(now.minusSeconds(3600));
        idleSession.setExpiresAt(now.plusSeconds(3600));

        // 4. Phiên khi API Cloud tạm lỗi mạng -> phải fail-safe giữ nguyên AUTHORIZED
        GuestSession unreachableSession = new GuestSession();
        unreachableSession.setId(UUID.fromString("00000000-0000-0000-0000-000000000067"));
        unreachableSession.setMacAddress("aa-bb-cc-dd-ee-ff");
        unreachableSession.setStatus(SessionStatus.AUTHORIZED);
        unreachableSession.setAuthorizedAt(now.minusSeconds(1800));
        unreachableSession.setExpiresAt(now.plusSeconds(5400));

        when(sessionRepository.findByStatusWithLocation(SessionStatus.AUTHORIZED))
                .thenReturn(List.of(onlineSession, ghostSession, idleSession, unreachableSession));
        when(cloudAdapter.isLiveCredentialsConfigured()).thenReturn(true);
        when(meshMonitor.getLiveConnectedClientMacs()).thenReturn(java.util.Set.of());

        when(cloudAdapter.fetchClientInfoFromCloud("a0-51-0b-30-8c-98"))
                .thenReturn(new com.wificaptive.gateway.dto.GwnClientLiveStatus(
                        true, true, false, "A0:51:0B:30:8C:98", "DESKTOP-GNQ6SIQ", "192.168.80.137",
                        "Windows", UUID.fromString("00000000-0000-0000-0000-000041093914"), UUID.fromString("00000000-0000-0000-0000-000059607655"), "EC:74:D7:98:B0:42", now.minusSeconds(120), true));
        when(cloudAdapter.fetchClientInfoFromCloud("02:4b:e0:42:62:48"))
                .thenReturn(com.wificaptive.gateway.dto.GwnClientLiveStatus.notFound("02:4B:E0:42:62:48"));
        when(cloudAdapter.fetchClientInfoFromCloud("5a-8a-27-70-52-15"))
                .thenReturn(new com.wificaptive.gateway.dto.GwnClientLiveStatus(
                        true, true, false, "5A:8A:27:70:52:15", "", "192.168.80.208",
                        "iOS", UUID.fromString("00000000-0000-0000-0000-000008800805"), UUID.fromString("00000000-0000-0000-0000-000004355120"), "EC:74:D7:98:B0:42", now.minusSeconds(2400), true));
        when(cloudAdapter.fetchClientInfoFromCloud("aa-bb-cc-dd-ee-ff"))
                .thenReturn(com.wificaptive.gateway.dto.GwnClientLiveStatus.unreachable("AA:BB:CC:DD:EE:FF"));

        var summary = cloudSyncService.syncActiveSessionsWithCloud("admin");

        assertTrue(summary.cloudConnected());
        assertEquals(4, summary.checkedCount());
        assertEquals(2, summary.onlineCount()); // onlineSession + unreachableSession (fail-safe)
        assertEquals(2, summary.expiredCount()); // ghostSession + idleSession
        assertEquals(1, summary.skippedCount()); // unreachableSession

        assertEquals(SessionStatus.AUTHORIZED, onlineSession.getStatus());
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000041093914"), onlineSession.getBytesDownloaded());
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000059607655"), onlineSession.getBytesUploaded());
        assertEquals("DESKTOP-GNQ6SIQ", onlineSession.getGuestName());

        assertEquals(SessionStatus.EXPIRED, ghostSession.getStatus());
        assertEquals(SessionStatus.EXPIRED, idleSession.getStatus());
        assertEquals(SessionStatus.AUTHORIZED, unreachableSession.getStatus());
        verify(sessionRepository).saveAll(any());
    }

    @Test
    void testSyncActiveSessionsWithCloud_KeepsPreSessionStaleAndTrafficGrowingClientsAndRestoresPrematureExpired() {
        var cloudAdapter = mock(com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter.class);
        var meshMonitor = mock(com.wificaptive.devices.mesh.MeshApMonitorService.class);

        GuestSessionService cloudSyncService = new GuestSessionService(
                sessionRepository, gatewayAdapter, auditService, accessLogRetentionService,
                cloudAdapter, meshMonitor, 30, 15);

        Instant now = Instant.now();

        // 1. Desktop vừa đăng nhập 5 phút trước, GWN giữ lastactiveTime cũ từ 4 tiếng trước (pre-session) -> phải GIỮ AUTHORIZED
        GuestSession desktopSession = new GuestSession();
        desktopSession.setId(UUID.fromString("00000000-0000-0000-0000-000000000093"));
        desktopSession.setMacAddress("a0-51-0b-30-8c-98");
        desktopSession.setGuestName("Guest User");
        desktopSession.setStatus(SessionStatus.AUTHORIZED);
        desktopSession.setAuthorizedAt(now.minusSeconds(300));
        desktopSession.setExpiresAt(now.plusSeconds(6900));

        // 2. Phiên có lưu lượng tăng thêm giữa 2 lần sync dù lastactiveTime cũ -> phải GIỮ AUTHORIZED
        GuestSession growingTrafficSession = new GuestSession();
        growingTrafficSession.setId(UUID.fromString("00000000-0000-0000-0000-000000000094"));
        growingTrafficSession.setMacAddress("11-22-33-44-55-66");
        growingTrafficSession.setStatus(SessionStatus.AUTHORIZED);
        growingTrafficSession.setAuthorizedAt(now.minusSeconds(3600));
        growingTrafficSession.setUpdatedAt(now.minusSeconds(1200));
        growingTrafficSession.setExpiresAt(now.plusSeconds(3600));
        growingTrafficSession.setBytesDownloaded(1_000_000L);
        growingTrafficSession.setBytesUploaded(500_000L);

        // 3. Phiên chưa hết TTL bị đóng nhầm trước đó (revokedBy=null) nhưng GWN Cloud xác nhận còn online -> phải KHÔI PHỤC AUTHORIZED
        GuestSession prematurelyExpired = new GuestSession();
        prematurelyExpired.setId(UUID.fromString("00000000-0000-0000-0000-000000000090"));
        prematurelyExpired.setMacAddress("1e-ac-d1-82-1c-15");
        prematurelyExpired.setStatus(SessionStatus.EXPIRED);
        prematurelyExpired.setAuthorizedAt(now.minusSeconds(2400));
        prematurelyExpired.setExpiresAt(now.plusSeconds(3000));
        prematurelyExpired.setBytesDownloaded(24_000_000L);
        prematurelyExpired.setBytesUploaded(19_000_000L);

        // 4. Phiên cũ đã bị thay thế ("Đăng nhập phiên mới thay thế") -> KHÔNG được khôi phục
        GuestSession replacedOld = new GuestSession();
        replacedOld.setId(UUID.fromString("00000000-0000-0000-0000-000000000091"));
        replacedOld.setMacAddress("96-82-f7-53-ed-8d");
        replacedOld.setStatus(SessionStatus.EXPIRED);
        replacedOld.setAuthorizedAt(now.minusSeconds(3000));
        replacedOld.setExpiresAt(now.plusSeconds(2400));
        replacedOld.setRevokeReason("Đăng nhập phiên mới thay thế");

        when(sessionRepository.findByStatusWithLocation(SessionStatus.AUTHORIZED))
                .thenReturn(List.of(desktopSession, growingTrafficSession));
        when(sessionRepository.findUnexpiredByStatusWithLocation(eq(SessionStatus.EXPIRED), any(Instant.class)))
                .thenReturn(List.of(prematurelyExpired, replacedOld));
        when(cloudAdapter.isLiveCredentialsConfigured()).thenReturn(true);
        when(meshMonitor.getLiveConnectedClientMacs()).thenReturn(java.util.Set.of());

        when(cloudAdapter.fetchClientInfoFromCloud("a0-51-0b-30-8c-98"))
                .thenReturn(new com.wificaptive.gateway.dto.GwnClientLiveStatus(
                        true, true, false, "A0:51:0B:30:8C:98", "DESKTOP-GNQ6SIQ", "192.168.80.137",
                        "Windows", UUID.fromString("00000000-0000-0000-0000-000099464038"), UUID.fromString("00000000-0000-0000-0000-000133353740"), "EC:74:D7:98:B0:42", now.minusSeconds(14400), true, true));
        when(cloudAdapter.fetchClientInfoFromCloud("11-22-33-44-55-66"))
                .thenReturn(new com.wificaptive.gateway.dto.GwnClientLiveStatus(
                        true, true, false, "11:22:33:44:55:66", "Phone", "192.168.80.199",
                        "Android", 2_500_000L, 900_000L, "EC:74:D7:98:B0:42", now.minusSeconds(2400), true, true));
        when(cloudAdapter.fetchClientInfoFromCloud("1e-ac-d1-82-1c-15"))
                .thenReturn(new com.wificaptive.gateway.dto.GwnClientLiveStatus(
                        true, true, false, "1E:AC:D1:82:1C:15", "", "192.168.80.206",
                        "Other", 33_338_636L, 25_688_137L, "EC:74:D7:98:B0:42", now.minusSeconds(180), true, true));

        var summary = cloudSyncService.syncActiveSessionsWithCloud("admin");

        assertTrue(summary.cloudConnected());
        assertEquals(3, summary.onlineCount());
        assertEquals(0, summary.expiredCount());
        assertEquals(SessionStatus.AUTHORIZED, desktopSession.getStatus());
        assertEquals(SessionStatus.AUTHORIZED, growingTrafficSession.getStatus());
        assertEquals(SessionStatus.AUTHORIZED, prematurelyExpired.getStatus());
        assertEquals(33_338_636L, prematurelyExpired.getBytesDownloaded());
        assertNull(prematurelyExpired.getRevokeReason());
        assertEquals(SessionStatus.EXPIRED, replacedOld.getStatus());
    }

    @Test
    void testEnforceHardwareMacBlock_RevokesActiveSessionsAndBlocksOnCloud() {
        var cloudAdapter = mock(com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter.class);
        var meshMonitor = mock(com.wificaptive.devices.mesh.MeshApMonitorService.class);
        GuestSessionService blockService = new GuestSessionService(
                sessionRepository, gatewayAdapter, auditService, accessLogRetentionService,
                cloudAdapter, meshMonitor, 15, 3);

        GuestSession active = new GuestSession();
        active.setId(UUID.fromString("00000000-0000-0000-0000-000000000088"));
        active.setSessionToken("sess_block_88");
        active.setMacAddress("aa:bb:cc:11:22:33");
        active.setIpAddress("192.168.80.120");
        active.setGatewayReference("GWN-BP-88");
        active.setStatus(SessionStatus.AUTHORIZED);

        when(sessionRepository.findAuthorizedByCleanMac("AABBCC112233")).thenReturn(List.of(active));
        when(gatewayAdapter.revokeSession(UUID.fromString("00000000-0000-0000-0000-000000000088"), "aa:bb:cc:11:22:33", "192.168.80.120", "GWN-BP-88"))
                .thenReturn(GatewayRevokeResult.success(false, "Revoked", 10));

        int revoked = blockService.enforceHardwareMacBlock("aa:bb:cc:11:22:33", "admin", "Spam");

        assertEquals(1, revoked);
        assertEquals(SessionStatus.REVOKED, active.getStatus());
        assertEquals("admin", active.getRevokedBy());
        assertEquals("Spam", active.getRevokeReason());
        verify(sessionRepository).saveAll(List.of(active));
        verify(cloudAdapter).blockMacAtHardwareLevel("aa:bb:cc:11:22:33");
    }

    @Test
    void testEnforceHardwareMacBlock_NoActiveDbSession_StillRevokesBypassAndBlocksHardware() {
        var cloudAdapter = mock(com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter.class);
        var meshMonitor = mock(com.wificaptive.devices.mesh.MeshApMonitorService.class);
        GuestSessionService blockService = new GuestSessionService(
                sessionRepository, gatewayAdapter, auditService, accessLogRetentionService,
                cloudAdapter, meshMonitor, 15, 3);

        when(sessionRepository.findAuthorizedByCleanMac("112233445566")).thenReturn(List.of());

        int revoked = blockService.enforceHardwareMacBlock("11:22:33:44:55:66", "admin", "Manual block");

        assertEquals(0, revoked);
        verify(gatewayAdapter).revokeSession(null, "11:22:33:44:55:66", null, "MANUAL_MAC_BLOCK");
        verify(cloudAdapter).blockMacAtHardwareLevel("11:22:33:44:55:66");

        blockService.releaseHardwareMacBlock("11:22:33:44:55:66");
        verify(cloudAdapter).unblockMacAtHardwareLevel("11:22:33:44:55:66");
    }
}
