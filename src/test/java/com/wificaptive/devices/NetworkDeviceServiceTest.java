package com.wificaptive.devices;

import java.util.UUID;

import com.wificaptive.audit.service.AuditService;
import com.wificaptive.devices.dto.DeviceSwapRequest;
import com.wificaptive.devices.dto.DeviceSyncSummaryDto;
import com.wificaptive.devices.dto.NetworkDeviceDto;
import com.wificaptive.devices.entity.DeviceSwapLog;
import com.wificaptive.devices.entity.NetworkDevice;
import com.wificaptive.devices.repository.DeviceSwapLogRepository;
import com.wificaptive.devices.repository.NetworkDeviceRepository;
import com.wificaptive.devices.service.NetworkDeviceService;
import com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter;
import com.wificaptive.gateway.dto.GwnDeviceSyncDto;
import com.wificaptive.gateway.dto.GwnRebootResult;
import com.wificaptive.locations.entity.WifiLocation;
import com.wificaptive.locations.repository.WifiLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NetworkDeviceServiceTest {

    @Mock
    private NetworkDeviceRepository deviceRepository;

    @Mock
    private DeviceSwapLogRepository swapLogRepository;

    @Mock
    private WifiLocationRepository locationRepository;

    @Mock
    private AuditService auditService;

    @Mock
    private GwnCloudGatewayAdapter gwnCloudGatewayAdapter;

    @Mock
    private com.wificaptive.incidents.service.IncidentTicketService incidentTicketService;

    @Mock
    private com.wificaptive.devices.mesh.MeshApMonitorService meshApMonitorService;

    @InjectMocks
    private NetworkDeviceService deviceService;

    private WifiLocation location;
    private NetworkDevice oldDevice;

    @BeforeEach
    void setUp() {
        location = new WifiLocation();
        location.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        location.setName("NVH Cát Bà");

        oldDevice = new NetworkDevice();
        oldDevice.setId(UUID.fromString("00000000-0000-0000-0000-000000000010"));
        oldDevice.setDeviceType("ROUTER");
        oldDevice.setSerialNumber("SN-OLD-001");
        oldDevice.setMacAddress("00:1A:2B:3C:4D:5E");
        oldDevice.setStatus("ONLINE");
        oldDevice.setLocation(location);
    }

    @Test
    void testSwapDevice_success() {
        DeviceSwapRequest req = new DeviceSwapRequest();
        req.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        req.setOldDeviceId(UUID.fromString("00000000-0000-0000-0000-000000000010"));
        req.setDeviceType("ROUTER");
        req.setNewSerialNumber("SN-NEW-999");
        req.setNewMacAddress("00:1A:2B:3C:4D:99");
        req.setNewModel("RB750Gr3");
        req.setNewVendor("Mikrotik");
        req.setSwapReason("Cháy cổng WAN do sét đánh");

        when(locationRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000001"))).thenReturn(Optional.of(location));
        when(deviceRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000010"))).thenReturn(Optional.of(oldDevice));
        when(deviceRepository.existsByMacAddress("00:1A:2B:3C:4D:99")).thenReturn(false);
        when(deviceRepository.existsBySerialNumber("SN-NEW-999")).thenReturn(false);
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> {
            NetworkDevice dev = inv.getArgument(0);
            if (dev.getId() == null) dev.setId(UUID.fromString("00000000-0000-0000-0000-000000000020"));
            return dev;
        });

        NetworkDeviceDto result = deviceService.swapDevice(req, "tech_admin");

        assertThat(result).isNotNull();
        assertThat(result.getSerialNumber()).isEqualTo("SN-NEW-999");
        assertThat(result.getMacAddress()).isEqualTo("00:1A:2B:3C:4D:99");
        assertThat(oldDevice.getStatus()).isEqualTo("DECOMMISSIONED");

        verify(swapLogRepository).save(any(DeviceSwapLog.class));
        verify(auditService).recordEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void testSyncFromGrandstream_success() {
        GwnDeviceSyncDto cloudDev = new GwnDeviceSyncDto(
                "00:1A:2B:3C:4D:5E",
                "GWN7002 Cat Ba",
                "GWN7002",
                "Grandstream",
                "192.168.1.50",
                "ONLINE",
                "1.0.9.15",
                20,
                55,
                UUID.fromString("00000000-0000-0000-0000-000000007200")
        );
        when(gwnCloudGatewayAdapter.fetchDevicesFromCloud()).thenReturn(List.of(cloudDev));
        when(deviceRepository.findByMacAddress("00:1A:2B:3C:4D:5E")).thenReturn(Optional.of(oldDevice));
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        DeviceSyncSummaryDto summary = deviceService.syncFromGrandstream("admin");

        assertThat(summary).isNotNull();
        assertThat(summary.getSyncedCount()).isEqualTo(1);
        assertThat(summary.getUpdatedCount()).isEqualTo(1);
        assertThat(oldDevice.getIpAddress()).isEqualTo("192.168.1.50");
        assertThat(oldDevice.getCpuUsagePercent()).isEqualTo(20);
        verify(auditService).recordEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void testRebootDevice_success() {
        when(deviceRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000010"))).thenReturn(Optional.of(oldDevice));
        when(gwnCloudGatewayAdapter.rebootDeviceOnCloud("00:1A:2B:3C:4D:5E"))
                .thenReturn(GwnRebootResult.success("Reboot ok", "00:1A:2B:3C:4D:5E", true, 50));
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        NetworkDeviceDto result = deviceService.rebootDevice(UUID.fromString("00000000-0000-0000-0000-000000000010"), "admin");

        assertThat(result).isNotNull();
        assertThat(oldDevice.getStatus()).isEqualTo("REBOOTING");
        verify(auditService).recordEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void testSyncFromGrandstream_whenDeviceOffline_triggersIncidentTicket() {
        GwnDeviceSyncDto cloudDev = new GwnDeviceSyncDto(
                "00:1A:2B:3C:4D:5E",
                "GWN7002 Cat Ba",
                "GWN7002",
                "Grandstream",
                "192.168.1.50",
                "OFFLINE",
                "1.0.9.15",
                0,
                0,
                0L
        );
        when(gwnCloudGatewayAdapter.fetchDevicesFromCloud()).thenReturn(List.of(cloudDev));
        when(deviceRepository.findByMacAddress("00:1A:2B:3C:4D:5E")).thenReturn(Optional.of(oldDevice));
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        DeviceSyncSummaryDto summary = deviceService.syncFromGrandstream("scheduler");

        assertThat(summary).isNotNull();
        assertThat(oldDevice.getStatus()).isEqualTo("OFFLINE");
        verify(incidentTicketService).recordDeviceFailureIncident(eq(UUID.fromString("00000000-0000-0000-0000-000000000001")), eq(UUID.fromString("00000000-0000-0000-0000-000000000010")), any(), eq("00:1A:2B:3C:4D:5E"), any());
    }

    @Test
    void testProcessDeviceAlarmWebhook_triggersIncidentAndUpdatesStatus() {
        when(deviceRepository.findByMacAddress("00:1A:2B:3C:4D:5E")).thenReturn(Optional.of(oldDevice));
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        NetworkDeviceDto result = deviceService.processDeviceAlarmWebhook(
                "00:1A:2B:3C:4D:5E",
                "OFFLINE",
                "DEVICE_OFFLINE",
                "Cáp quang NVH bị đứt"
        );

        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo("OFFLINE");
        verify(incidentTicketService).recordDeviceFailureIncident(eq(UUID.fromString("00000000-0000-0000-0000-000000000001")), eq(UUID.fromString("00000000-0000-0000-0000-000000000010")), any(), eq("00:1A:2B:3C:4D:5E"), any());
        verify(auditService).recordEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void testSyncFromGrandstream_newDevices_classifiesRouterAndApWithoutDefaultLocation() {
        GwnDeviceSyncDto routerDto = new GwnDeviceSyncDto(
                "EC:74:D7:98:B0:42", "GWN7002", "GWN7002", "Grandstream",
                "192.168.80.1", "ONLINE", "1.0.11.18", 10, 35, UUID.fromString("00000000-0000-0000-0000-000000001000")
        );
        GwnDeviceSyncDto apDto = new GwnDeviceSyncDto(
                "C0:74:AD:11:22:33", "GWN7660", "GWN7660", "Grandstream",
                "192.168.80.20", "ONLINE", "1.0.25.10", 8, 30, UUID.fromString("00000000-0000-0000-0000-000000001000")
        );

        when(gwnCloudGatewayAdapter.fetchDevicesFromCloud()).thenReturn(List.of(routerDto, apDto));
        when(deviceRepository.findByMacAddress(any())).thenReturn(Optional.empty());
        when(deviceRepository.findByCleanMac(any())).thenReturn(Optional.empty());
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        DeviceSyncSummaryDto summary = deviceService.syncFromGrandstream("admin");

        assertThat(summary.getSyncedCount()).isEqualTo(2);
        assertThat(summary.getCreatedCount()).isEqualTo(2);
        assertThat(summary.getDevices()).hasSize(2);
        assertThat(summary.getDevices().get(0).getDeviceType()).isEqualTo("ROUTER");
        assertThat(summary.getDevices().get(0).getLocationId()).isNull();
        assertThat(summary.getDevices().get(1).getDeviceType()).isEqualTo("ACCESS_POINT");
        assertThat(summary.getDevices().get(1).getLocationId()).isNull();
        verifyNoInteractions(locationRepository);
    }

    @Test
    void testSyncFromGrandstream_whenCloudReturnsEmpty_returnsZeroSynced() {
        when(gwnCloudGatewayAdapter.fetchDevicesFromCloud()).thenReturn(List.of());

        DeviceSyncSummaryDto summary = deviceService.syncFromGrandstream("admin");

        assertThat(summary.getSyncedCount()).isEqualTo(0);
        assertThat(summary.getCreatedCount()).isEqualTo(0);
        assertThat(summary.getUpdatedCount()).isEqualTo(0);
        assertThat(summary.getMessage()).contains("0 thiết bị");
        verifyNoInteractions(deviceRepository);
    }

    @Test
    void testCreateAndAssignDeviceToLocation_success() {
        com.wificaptive.devices.dto.NetworkDeviceUpsertRequest req =
                new com.wificaptive.devices.dto.NetworkDeviceUpsertRequest();
        req.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        req.setName("Router chính NVH");
        req.setDeviceType("ROUTER");
        req.setMacAddress("ec-74-d7-98-b0-99");
        req.setSerialNumber("EC74D798B099");
        req.setModel("GWN7002");
        req.setVendor("Grandstream");
        req.setGwnNetworkId("2214");

        when(deviceRepository.existsByMacAddress("EC:74:D7:98:B0:99")).thenReturn(false);
        when(deviceRepository.existsBySerialNumber("EC74D798B099")).thenReturn(false);
        when(locationRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000001"))).thenReturn(Optional.of(location));
        when(deviceRepository.save(any(NetworkDevice.class))).thenAnswer(inv -> {
            NetworkDevice d = inv.getArgument(0);
            d.setId(UUID.fromString("00000000-0000-0000-0000-000000000055"));
            return d;
        });

        NetworkDeviceDto created = deviceService.createDevice(req, "admin");

        assertThat(created.getId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000055"));
        assertThat(created.getLocationId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        assertThat(created.getName()).isEqualTo("Router chính NVH");
        assertThat(created.getMacAddress()).isEqualTo("EC:74:D7:98:B0:99");
        assertThat(created.getGwnNetworkId()).isEqualTo("2214");

        // Re-assign / unassign
        com.wificaptive.devices.dto.AssignDeviceLocationRequest unassignReq =
                new com.wificaptive.devices.dto.AssignDeviceLocationRequest();
        unassignReq.setLocationId(null);
        when(deviceRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000055"))).thenReturn(Optional.of(oldDevice));

        NetworkDeviceDto unassigned = deviceService.assignDeviceToLocation(UUID.fromString("00000000-0000-0000-0000-000000000055"), unassignReq, "admin");
        assertThat(unassigned.getLocationId()).isNull();
    }

    @Test
    void testGetGwnPortStatusByLocation_whenNoRouterAssigned_returnsEmptyWithoutDefaultFallback() {
        when(deviceRepository.findByLocationId(UUID.fromString("00000000-0000-0000-0000-000000000002"))).thenReturn(List.of());

        java.util.Map<String, Object> result = deviceService.getGwnPortStatus(UUID.fromString("00000000-0000-0000-0000-000000000002"));

        assertThat(result.get("apiReachable")).isEqualTo(false);
        assertThat(result.get("routerAssigned")).isEqualTo(false);
        assertThat((java.util.List<?>) result.get("ports")).isEmpty();
        verifyNoInteractions(gwnCloudGatewayAdapter);
    }

    @Test
    void testGetGwnPortStatusByLocation_whenRouterAssigned_queriesSiteRouterPorts() {
        oldDevice.setName("Router TDP 1");
        oldDevice.setGwnNetworkId("2214");
        java.util.Map<String, Boolean> lan = new java.util.LinkedHashMap<>();
        lan.put("4", true);
        lan.put("5", false);
        when(deviceRepository.findByLocationId(UUID.fromString("00000000-0000-0000-0000-000000000001"))).thenReturn(List.of(oldDevice));
        when(gwnCloudGatewayAdapter.fetchRouterPorts("001A2B3C4D5E", "2214"))
                .thenReturn(new com.wificaptive.gateway.dto.GwnRouterPorts(true, lan));

        java.util.Map<String, Object> result = deviceService.getGwnPortStatus(UUID.fromString("00000000-0000-0000-0000-000000000001"));

        assertThat(result.get("apiReachable")).isEqualTo(true);
        assertThat(result.get("routerAssigned")).isEqualTo(true);
        assertThat(result.get("gwnName")).isEqualTo("Router TDP 1");
        assertThat((java.util.List<?>) result.get("ports")).hasSize(2);
        verify(gwnCloudGatewayAdapter, never()).fetchRouterPorts();
    }
}

