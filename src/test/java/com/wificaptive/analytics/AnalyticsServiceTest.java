package com.wificaptive.analytics;

import com.wificaptive.analytics.dto.AuthFunnelStepDto;
import com.wificaptive.analytics.dto.DashboardOverviewDto;
import com.wificaptive.analytics.service.AnalyticsService;
import com.wificaptive.archive.repository.DailyLocationSessionStatsRepository;
import com.wificaptive.devices.repository.DeviceRepository;
import com.wificaptive.devices.repository.NetworkDeviceRepository;
import com.wificaptive.gateway.adapter.GatewayAdapter;
import com.wificaptive.gateway.dto.GatewayStatusDto;
import com.wificaptive.locations.repository.WifiLocationRepository;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock private GuestSessionRepository sessionRepository;
    @Mock private WifiLocationRepository locationRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private GatewayAdapter gatewayAdapter;
    @Mock private NetworkDeviceRepository networkDeviceRepository;
    @Mock private DailyLocationSessionStatsRepository dailyStatsRepository;

    private AnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        analyticsService = new AnalyticsService(
                sessionRepository,
                locationRepository,
                deviceRepository,
                gatewayAdapter,
                networkDeviceRepository
        );
        analyticsService.setDailyStatsRepository(dailyStatsRepository);
    }

    @Test
    void testOverviewAndFunnelMergeHotAndArchivedSessionStats() {
        when(sessionRepository.count()).thenReturn(25L);
        when(dailyStatsRepository.sumAllSessions()).thenReturn(75L);
        when(sessionRepository.countActiveSessions(any())).thenReturn(10L);
        when(sessionRepository.countSessionsSince(any())).thenReturn(5L);
        when(locationRepository.countByDeletedFalse()).thenReturn(2L);
        when(networkDeviceRepository.findOnlineRouterLocationIds()).thenReturn(Set.of(UUID.randomUUID()));
        when(locationRepository.findByActiveTrueAndDeletedFalse()).thenReturn(List.of());
        when(deviceRepository.count()).thenReturn(50L);
        when(gatewayAdapter.getStatus()).thenReturn(new GatewayStatusDto());

        when(sessionRepository.countSessionsByStatusGroup())
                .thenReturn(List.<Object[]>of(new Object[]{SessionStatus.EXPIRED, 15L}));
        when(dailyStatsRepository.sumSessionsByStatusGroup())
                .thenReturn(List.<Object[]>of(new Object[]{SessionStatus.EXPIRED, 75L}));

        when(sessionRepository.countSessionsByLocation())
                .thenReturn(List.<Object[]>of(new Object[]{"NVH A", 25L}));
        when(dailyStatsRepository.sumSessionsGroupByLocationName())
                .thenReturn(List.<Object[]>of(new Object[]{"NVH A", 75L}));

        DashboardOverviewDto overview = analyticsService.getOverview();
        assertEquals(100L, overview.getTotalSessions());
        assertEquals(90L, overview.getSessionsByStatus().get("EXPIRED"));
        assertEquals(1, overview.getLocationDistribution().size());
        assertEquals(100L, overview.getLocationDistribution().get(0).getSessionCount());

        when(sessionRepository.countSessionsNotPending()).thenReturn(20L);
        when(dailyStatsRepository.sumSessionsNotPending()).thenReturn(70L);
        when(sessionRepository.countSessionsWithOtp()).thenReturn(18L);
        when(dailyStatsRepository.sumSessionsWithOtp()).thenReturn(65L);
        when(sessionRepository.countSessionsAuthenticated()).thenReturn(15L);
        when(dailyStatsRepository.sumSessionsAuthenticated()).thenReturn(60L);

        List<AuthFunnelStepDto> funnel = analyticsService.getAuthenticationFunnel();
        assertEquals(100L, funnel.get(0).count());
        assertEquals(90L, funnel.get(1).count());
        assertEquals(83L, funnel.get(2).count());
        assertEquals(75L, funnel.get(3).count());
        assertEquals(10L, funnel.get(4).count());
    }
}
