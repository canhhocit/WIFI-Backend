package com.wificaptive.devices.dto;
import java.util.UUID;

public class AssignDeviceLocationRequest {

    private UUID locationId;
    private String name;
    private String gwnNetworkId;

    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID locationId) { this.locationId = locationId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getGwnNetworkId() { return gwnNetworkId; }
    public void setGwnNetworkId(String gwnNetworkId) { this.gwnNetworkId = gwnNetworkId; }
}
