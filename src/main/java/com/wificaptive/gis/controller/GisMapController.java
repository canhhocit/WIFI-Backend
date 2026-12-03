package com.wificaptive.gis.controller;

import org.springframework.security.access.prepost.PreAuthorize;

import com.wificaptive.common.dto.ApiResponse;
import com.wificaptive.devices.repository.NetworkDeviceRepository;
import com.wificaptive.geography.entity.AdministrativeUnit;
import com.wificaptive.gis.dto.GisLocationPinDto;
import com.wificaptive.incidents.repository.IncidentTicketRepository;
import com.wificaptive.locations.entity.WifiLocation;
import com.wificaptive.locations.repository.WifiLocationRepository;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/gis")
@ConditionalOnProperty(name = "app.gis.enabled", havingValue = "true", matchIfMissing = false)
@PreAuthorize("@rbac.hasPermission('LOCATIONS', 'VIEW')")
public class GisMapController {

    private final WifiLocationRepository locationRepository;
    private final GuestSessionRepository sessionRepository;
    private final NetworkDeviceRepository deviceRepository;
    private final IncidentTicketRepository incidentRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.wificaptive.geography.service.AdminScopeService adminScopeService;

    public GisMapController(WifiLocationRepository locationRepository,
                             GuestSessionRepository sessionRepository,
                             NetworkDeviceRepository deviceRepository,
                             IncidentTicketRepository incidentRepository) {
        this.locationRepository = locationRepository;
        this.sessionRepository = sessionRepository;
        this.deviceRepository = deviceRepository;
        this.incidentRepository = incidentRepository;
    }

    @GetMapping("/locations")
    @Transactional(readOnly = true)
    public ApiResponse<List<GisLocationPinDto>> getGisLocations() {
        List<WifiLocation> locations;
        try {
            locations = locationRepository.findAllWithAdminUnitAndDeletedFalse();
        } catch (Exception e) {
            locations = locationRepository.findByDeletedFalse(org.springframework.data.domain.Pageable.unpaged()).getContent();
        }

        java.util.Set<Long> scopedUnitIds = adminScopeService != null ? adminScopeService.getCurrentUserScopedUnitIds() : null;
        if (scopedUnitIds != null) {
            locations = locations.stream()
                    .filter(loc -> loc.getAdminUnit() != null && scopedUnitIds.contains(loc.getAdminUnit().getId()))
                    .toList();
        }

        // Pre-aggregate devices, active sessions, and open incidents in 3 bulk GROUP BY queries (eliminates N+1)
        Map<Long, int[]> deviceStatsByLoc = new HashMap<>(); // [total, online, hasRouter(0/1), routerOnline(0/1)]
        try {
            for (Object[] row : deviceRepository.summarizeDevicesByLocation()) {
                Long locId = ((Number) row[0]).longValue();
                String devType = row[1] != null ? row[1].toString() : "";
                String devStatus = row[2] != null ? row[2].toString() : "";
                int count = ((Number) row[3]).intValue();
                int[] st = deviceStatsByLoc.computeIfAbsent(locId, k -> new int[4]);
                st[0] += count;
                boolean isOnline = "ONLINE".equals(devStatus) || "ACTIVE".equals(devStatus);
                if (isOnline) {
                    st[1] += count;
                }
                if ("ROUTER".equals(devType) && count > 0) {
                    st[2] = 1;
                    if (isOnline) {
                        st[3] = 1;
                    }
                }
            }
        } catch (Exception ignored) {
        }

        Map<Long, Integer> activeSessionsByLoc = new HashMap<>();
        try {
            for (Object[] row : sessionRepository.countSessionsGroupByLocationAndStatus(SessionStatus.AUTHORIZED)) {
                if (row[0] != null && row[1] != null) {
                    activeSessionsByLoc.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
                }
            }
        } catch (Exception ignored) {
        }

        Map<Long, Integer> openIncidentsByLoc = new HashMap<>();
        try {
            for (Object[] row : incidentRepository.countIncidentsGroupByLocationAndStatusIn(List.of("OPEN", "IN_PROGRESS"))) {
                if (row[0] != null && row[1] != null) {
                    openIncidentsByLoc.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
                }
            }
        } catch (Exception ignored) {
        }

        List<GisLocationPinDto> result = new ArrayList<>();

        for (WifiLocation loc : locations) {
            GisLocationPinDto dto = new GisLocationPinDto();
            dto.setId(loc.getId());
            dto.setSlug(loc.getSlug());
            dto.setName(loc.getName());
            dto.setLocationCode(loc.getLocationCode() != null ? loc.getLocationCode() : (loc.getSlug() != null ? loc.getSlug().toUpperCase() : "NVH-" + loc.getId()));
            dto.setAddress(loc.getAddress());

            // Coordinates (default to center of Hai Phong if not set)
            dto.setLatitude(loc.getLatitude() != null ? loc.getLatitude() : 20.8449);
            dto.setLongitude(loc.getLongitude() != null ? loc.getLongitude() : 106.6881);

            // Administrative unit resolution (2-tier: City -> Phường / Xã / Đặc khu)
            if (loc.getAdminUnit() != null) {
                AdministrativeUnit unit = loc.getAdminUnit();
                dto.setAdminUnitId(unit.getId());
                dto.setAdminUnitName(unit.getName());

                String unitLabel = unit.getName();
                if (unit.getLevel() != null && unit.getLevel() == 3 && unit.getParent() != null) {
                    unitLabel = unit.getParent().getName();
                }
                dto.setDistrictName(unitLabel);
            } else {
                dto.setDistrictName(null);
            }

            dto.setIspName(loc.getIspName() != null ? loc.getIspName() : "Viettel");
            dto.setCircuitCode(loc.getCircuitCode());
            dto.setActive(loc.isActive());

            int[] devStats = deviceStatsByLoc.get(loc.getId());
            dto.setTotalDevices(devStats != null ? devStats[0] : 0);
            dto.setOnlineDevices(devStats != null ? devStats[1] : 0);
            boolean hasGwnRouter = devStats != null && devStats[2] == 1;
            boolean gwnRouterOnline = devStats != null && devStats[3] == 1;
            dto.setHasGwnRouter(hasGwnRouter);

            // Map status accurately: chỉ ONLINE khi điểm đang bật VÀ có Router GWN đang ONLINE gắn vào
            String status = "ONLINE";
            if (!loc.isActive() || "INACTIVE".equalsIgnoreCase(loc.getStatus())) {
                status = "OFFLINE";
            } else if ("MAINTENANCE".equalsIgnoreCase(loc.getStatus())) {
                status = "DEGRADED";
            } else if (!hasGwnRouter || !gwnRouterOnline) {
                status = "OFFLINE";
            }
            dto.setStatus(status);

            dto.setActiveSessionsCount(activeSessionsByLoc.getOrDefault(loc.getId(), 0));
            dto.setOpenIncidentsCount(openIncidentsByLoc.getOrDefault(loc.getId(), 0));

            result.add(dto);
        }

        return ApiResponse.ok(result);
    }
}
