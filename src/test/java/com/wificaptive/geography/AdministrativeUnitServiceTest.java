package com.wificaptive.geography;

import java.util.UUID;

import com.wificaptive.geography.dto.AdminUnitCreateRequest;
import com.wificaptive.geography.dto.AdminUnitDto;
import com.wificaptive.geography.dto.MergeUnitsRequest;
import com.wificaptive.geography.entity.AdministrativeUnit;
import com.wificaptive.geography.repository.AdministrativeUnitRepository;
import com.wificaptive.geography.service.AdministrativeUnitService;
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
class AdministrativeUnitServiceTest {

    @Mock
    private AdministrativeUnitRepository unitRepository;

    @Mock
    private WifiLocationRepository locationRepository;

    @InjectMocks
    private AdministrativeUnitService unitService;

    private AdministrativeUnit city;
    private AdministrativeUnit district;

    @BeforeEach
    void setUp() {
        city = new AdministrativeUnit("HP", "Thành phố Hải Phòng", 1, "/HP/");
        city.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

        district = new AdministrativeUnit("HP_HB", "Quận Hồng Bàng", 2, "/HP/HP_HB/");
        district.setId(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        district.setParent(city);
    }

    @Test
    void testCreateUnit_successWithPathGeneration() {
        AdminUnitCreateRequest req = new AdminUnitCreateRequest();
        req.setCode("HP_HB_P01");
        req.setName("Phường Hoàng Văn Thụ");
        req.setLevel(3);
        req.setParentId(UUID.fromString("00000000-0000-0000-0000-000000000002"));

        when(unitRepository.findByCode("HP_HB_P01")).thenReturn(Optional.empty());
        when(unitRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000002"))).thenReturn(Optional.of(district));
        when(unitRepository.save(any(AdministrativeUnit.class))).thenAnswer(invocation -> {
            AdministrativeUnit u = invocation.getArgument(0);
            u.setId(UUID.fromString("00000000-0000-0000-0000-000000000003"));
            return u;
        });

        AdminUnitDto result = unitService.createUnit(req);

        assertThat(result).isNotNull();
        assertThat(result.getCode()).isEqualTo("HP_HB_P01");
        assertThat(result.getPath()).isEqualTo("/HP/HP_HB/HP_HB_P01/");
        assertThat(result.getLevel()).isEqualTo(3);
        verify(unitRepository).save(any(AdministrativeUnit.class));
    }

    @Test
    void testMergeUnits_success() {
        AdministrativeUnit sourceUnit = new AdministrativeUnit("HP_HB_OLD", "Xã Cũ", 3, "/HP/HP_HB/OLD/");
        sourceUnit.setId(UUID.fromString("00000000-0000-0000-0000-000000000010"));

        AdministrativeUnit targetUnit = new AdministrativeUnit("HP_HB_NEW", "Xã Mới", 3, "/HP/HP_HB/NEW/");
        targetUnit.setId(UUID.fromString("00000000-0000-0000-0000-000000000020"));

        MergeUnitsRequest req = new MergeUnitsRequest();
        req.setSourceUnitIds(List.of(UUID.fromString("00000000-0000-0000-0000-000000000010")));
        req.setTargetUnitId(UUID.fromString("00000000-0000-0000-0000-000000000020"));

        when(unitRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000020"))).thenReturn(Optional.of(targetUnit));
        when(unitRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000010"))).thenReturn(Optional.of(sourceUnit));

        unitService.mergeUnits(req);

        assertThat(sourceUnit.getStatus()).isEqualTo("MERGED");
        assertThat(sourceUnit.getMergedTo()).isEqualTo(targetUnit);
        verify(unitRepository).save(sourceUnit);
        verify(locationRepository).reassignLocationsAdminUnit(UUID.fromString("00000000-0000-0000-0000-000000000010"), UUID.fromString("00000000-0000-0000-0000-000000000020"));
    }
}

