package com.wificaptive.incidents;

import java.util.UUID;

import com.wificaptive.incidents.dto.*;
import com.wificaptive.incidents.entity.CitizenIssueReport;
import com.wificaptive.incidents.entity.IncidentTicket;
import com.wificaptive.incidents.repository.CitizenIssueReportRepository;
import com.wificaptive.incidents.repository.IncidentTicketRepository;
import com.wificaptive.incidents.repository.IncidentUpdateRepository;
import com.wificaptive.incidents.service.IncidentTicketService;
import com.wificaptive.locations.entity.WifiLocation;
import com.wificaptive.locations.repository.WifiLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentTicketServiceTest {

    @Mock
    private IncidentTicketRepository ticketRepository;

    @Mock
    private IncidentUpdateRepository updateRepository;

    @Mock
    private CitizenIssueReportRepository citizenReportRepository;

    @Mock
    private WifiLocationRepository locationRepository;

    @Mock
    private com.wificaptive.devices.repository.NetworkDeviceRepository networkDeviceRepository;

    private IncidentTicketService incidentService;

    @BeforeEach
    void setUp() {
        incidentService = new IncidentTicketService(
                ticketRepository,
                updateRepository,
                citizenReportRepository,
                locationRepository,
                networkDeviceRepository
        );
    }

    @Test
    void testCreateAssignAndResolveIncident() {
        CreateIncidentRequest req = new CreateIncidentRequest();
        req.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        req.setIncidentType("FIBER_CUT");
        req.setSeverity("CRITICAL");
        req.setTitle("Đứt cáp quang tuyến An Dương");
        req.setSlaHours(4);

        IncidentTicket t = new IncidentTicket();
        t.setId(UUID.fromString("00000000-0000-0000-0000-000000000101"));
        t.setTicketCode("SC-20261028-0101");
        t.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        t.setSeverity("CRITICAL");
        t.setStatus("NEW");
        t.setSlaDeadline(Instant.now().plus(4, ChronoUnit.HOURS));

        when(ticketRepository.save(any(IncidentTicket.class))).thenReturn(t);
        when(ticketRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000101"))).thenReturn(Optional.of(t));

        IncidentTicketDto created = incidentService.createTicket(req, "system_alert");
        assertNotNull(created);
        assertEquals("NEW", created.getStatus());

        // Assign
        AssignIncidentRequest assignReq = new AssignIncidentRequest();
        assignReq.setAssignedTo("Viettel_Engineer_01");
        IncidentTicketDto assigned = incidentService.assignTicket(UUID.fromString("00000000-0000-0000-0000-000000000101"), assignReq, "lead_dispatcher");
        assertEquals("ASSIGNED", assigned.getStatus());
        assertEquals("Viettel_Engineer_01", assigned.getAssignedTo());

        // Resolve
        ResolveIncidentRequest resolveReq = new ResolveIncidentRequest();
        resolveReq.setResolutionNotes("Hàn nối lại sợi quang suy hao 0.02dB");
        IncidentTicketDto resolved = incidentService.resolveTicket(UUID.fromString("00000000-0000-0000-0000-000000000101"), resolveReq, "Viettel_Engineer_01");
        assertEquals("RESOLVED", resolved.getStatus());
        assertNotNull(resolved.getResolvedAt());
    }

    @Test
    void resolveDeviceRecoveredIncidents_closesOnlyHardwareTicketsForThatDevice() {
        IncidentTicket hw = new IncidentTicket();
        hw.setId(UUID.fromString("00000000-0000-0000-0000-000000000301"));
        hw.setTicketCode("SC-20261125-0301");
        hw.setDeviceId(UUID.fromString("00000000-0000-0000-0000-000000000050"));
        hw.setIncidentType("HARDWARE_FAULT");
        hw.setStatus("NEW");

        IncidentTicket other = new IncidentTicket();
        other.setId(UUID.fromString("00000000-0000-0000-0000-000000000302"));
        other.setTicketCode("SC-20261125-0302");
        other.setDeviceId(UUID.fromString("00000000-0000-0000-0000-000000000050"));
        other.setIncidentType("SYSTEM_DEGRADATION"); // phiếu nghiệp vụ khác -> KHÔNG tự đóng
        other.setStatus("NEW");

        when(ticketRepository.findByDeviceIdAndStatusIn(eq(UUID.fromString("00000000-0000-0000-0000-000000000050")), anyList()))
                .thenReturn(List.of(hw, other));
        when(ticketRepository.save(any(IncidentTicket.class))).thenAnswer(i -> i.getArgument(0));

        int n = incidentService.resolveDeviceRecoveredIncidents(UUID.fromString("00000000-0000-0000-0000-000000000050"), null);

        assertEquals(1, n);
        assertEquals("RESOLVED", hw.getStatus());
        assertNotNull(hw.getResolvedAt());
        assertEquals("NEW", other.getStatus());
    }

    @Test
    void resolvePortRecoveredIncidents_matchesByPortMarkerInTitle() {
        IncidentTicket lan5 = new IncidentTicket();
        lan5.setId(UUID.fromString("00000000-0000-0000-0000-000000000401"));
        lan5.setTicketCode("SC-20261125-0401");
        lan5.setDeviceId(UUID.fromString("00000000-0000-0000-0000-000000000009"));
        lan5.setIncidentType("HARDWARE_FAULT");
        lan5.setStatus("ASSIGNED");
        lan5.setTitle("AP cổng LAN5 mất kết nối");

        IncidentTicket lan6 = new IncidentTicket();
        lan6.setId(UUID.fromString("00000000-0000-0000-0000-000000000402"));
        lan6.setTicketCode("SC-20261125-0402");
        lan6.setDeviceId(UUID.fromString("00000000-0000-0000-0000-000000000009"));
        lan6.setIncidentType("HARDWARE_FAULT");
        lan6.setStatus("NEW");
        lan6.setTitle("AP cổng LAN6 mất kết nối");

        when(ticketRepository.findByDeviceIdAndStatusIn(eq(UUID.fromString("00000000-0000-0000-0000-000000000009")), anyList()))
                .thenReturn(List.of(lan5, lan6));
        when(ticketRepository.save(any(IncidentTicket.class))).thenAnswer(i -> i.getArgument(0));

        int n = incidentService.resolvePortRecoveredIncidents(UUID.fromString("00000000-0000-0000-0000-000000000009"), null, "5", null);

        assertEquals(1, n);
        assertEquals("RESOLVED", lan5.getStatus());
        assertEquals("NEW", lan6.getStatus()); // cổng LAN6 không bị đụng
    }

    @Test
    void testRecordCitizenReport_AutoCreatesIncidentOn3ReportsIn30Mins() {
        WifiLocation loc = new WifiLocation();
        loc.setId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        loc.setName("Nhà văn hóa Thôn 5, Thủy Nguyên");
        loc.setSlug("hp-tn-nvh05");

        when(locationRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000005"))).thenReturn(Optional.of(loc));

        CitizenIssueReport rep1 = new CitizenIssueReport();
        rep1.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        rep1.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        rep1.setIssueType("SLOW_CONNECTION");

        CitizenIssueReport rep2 = new CitizenIssueReport();
        rep2.setId(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        rep2.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        rep2.setIssueType("SLOW_CONNECTION");

        CitizenIssueReport rep3 = new CitizenIssueReport();
        rep3.setId(UUID.fromString("00000000-0000-0000-0000-000000000003"));
        rep3.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        rep3.setIssueType("CANNOT_CONNECT");

        List<CitizenIssueReport> pending = new ArrayList<>(List.of(rep1, rep2, rep3));

        when(citizenReportRepository.save(any(CitizenIssueReport.class))).thenAnswer(invocation -> {
            CitizenIssueReport arg = invocation.getArgument(0);
            if (arg.getId() == null) arg.setId(UUID.fromString("00000000-0000-0000-0000-000000000003"));
            return arg;
        });

        when(citizenReportRepository.findByLocationIdAndCreatedAtAfterAndIncidentTicketIdIsNullOrderByCreatedAtAsc(eq(UUID.fromString("00000000-0000-0000-0000-000000000005")), any(Instant.class)))
                .thenReturn(pending);

        when(ticketRepository.findByLocationIdAndStatusIn(eq(UUID.fromString("00000000-0000-0000-0000-000000000005")), anyList()))
                .thenReturn(Collections.emptyList());

        IncidentTicket autoTicket = new IncidentTicket();
        autoTicket.setId(UUID.fromString("00000000-0000-0000-0000-000000000201"));
        autoTicket.setTicketCode("SC-20261113-0201");
        autoTicket.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        autoTicket.setStatus("NEW");

        when(ticketRepository.save(any(IncidentTicket.class))).thenReturn(autoTicket);

        CreateCitizenReportRequest req = new CreateCitizenReportRequest();
        req.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        req.setIssueType("CANNOT_CONNECT");
        req.setDescription("Mạng không load được trang web");
        req.setPhoneNumber("0988123456");

        CitizenReportResponse res = incidentService.recordCitizenReport(req, "192.168.1.100");

        assertNotNull(res);
        assertTrue(res.isIncidentCreated(), "Should trigger automatic incident creation when >= 3 reports in 30 mins");
        assertEquals("SC-20261113-0201", res.getTicketCode());
        assertEquals("Nhà văn hóa Thôn 5, Thủy Nguyên", res.getLocationName());
        verify(ticketRepository, times(1)).save(any(IncidentTicket.class));
    }
}

