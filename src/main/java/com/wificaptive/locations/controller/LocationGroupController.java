package com.wificaptive.locations.controller;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;

import com.wificaptive.common.dto.ApiResponse;
import com.wificaptive.locations.dto.CreateLocationGroupRequest;
import com.wificaptive.locations.dto.LocationGroupDto;
import com.wificaptive.locations.service.LocationGroupService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping({"/api/v1/admin/location-groups", "/v1/admin/location-groups"})
@PreAuthorize("@rbac.hasPermission('LOCATIONS', 'VIEW')")
public class LocationGroupController {

    private final LocationGroupService groupService;

    public LocationGroupController(LocationGroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    public ApiResponse<List<LocationGroupDto>> getGroups() {
        return ApiResponse.ok(groupService.getAllGroups());
    }

    @GetMapping("/{id}")
    public ApiResponse<LocationGroupDto> getGroupById(@PathVariable("id") UUID id) {
        return ApiResponse.ok(groupService.getGroupById(id));
    }

    @PreAuthorize("@rbac.hasPermission('LOCATIONS', 'EDIT')")
    @PostMapping
    public ApiResponse<LocationGroupDto> createGroup(@Valid @RequestBody CreateLocationGroupRequest req) {
        return ApiResponse.ok("Tạo nhóm điểm tùy biến thành công", groupService.createGroup(req));
    }

    @PreAuthorize("@rbac.hasPermission('LOCATIONS', 'EDIT')")
    @PutMapping("/{id}")
    public ApiResponse<LocationGroupDto> updateGroup(@PathVariable("id") UUID id, @Valid @RequestBody CreateLocationGroupRequest req) {
        return ApiResponse.ok("Cập nhật nhóm điểm thành công", groupService.updateGroup(id, req));
    }

    @PreAuthorize("@rbac.hasPermission('LOCATIONS', 'DELETE')")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteGroup(@PathVariable("id") UUID id) {
        groupService.deleteGroup(id);
        return ApiResponse.ok("Xóa nhóm điểm thành công", null);
    }

    @PreAuthorize("@rbac.hasPermission('LOCATIONS', 'EDIT')")
    @PostMapping("/{id}/assign")
    public ApiResponse<LocationGroupDto> assignLocations(@PathVariable("id") UUID id, @RequestBody List<UUID> locationIds) {
        return ApiResponse.ok("Gán điểm vào nhóm thành công", groupService.assignLocationsToGroup(id, locationIds));
    }
}
