package com.wificaptive.devices.mesh;
import java.util.UUID;

import com.wificaptive.common.lock.DistributedLockService;
import com.wificaptive.devices.entity.NetworkDevice;
import com.wificaptive.devices.repository.NetworkDeviceRepository;
import com.wificaptive.incidents.service.IncidentTicketService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giám sát trực tiếp các thiết bị mesh (Access Point) bằng API ubus của chính thiết bị.
 *
 * Grandstream GWN/GDMS không nhìn thấy mesh vì mesh đặt IP tĩnh (không xin DHCP), nên trạng thái,
 * SSID, client và RSSI của mesh chỉ lấy được bằng cách hỏi thẳng thiết bị. Máy chủ chạy module này
 * phải có đường mạng tới LAN của điểm phát (chạy tại chỗ, hoặc VPN từ gateway về máy chủ).
 *
 * Bật bằng {@code app.mesh-ap.enabled=true}. Khi tắt, AP được báo là "chưa giám sát" — không
 * hiển thị trạng thái giả.
 */
@Service
public class MeshApMonitorService {

    private static final Logger log = LoggerFactory.getLogger(MeshApMonitorService.class);

    public static final String SOURCE_MESH_LIVE = "MESH_LIVE";
    public static final String SOURCE_NOT_MONITORED = "NOT_MONITORED";
    /** On/off suy ra từ Grandstream GWN Cloud (mesh hiện như client nối cổng LAN của GWN7002). */
    public static final String SOURCE_GWN_ONLINE = "GWN_ONLINE";
    public static final String SOURCE_GWN_OFFLINE = "GWN_OFFLINE";

    private final MeshApClient client;
    private final NetworkDeviceRepository deviceRepository;
    private final IncidentTicketService incidentTicketService;
    private final TransactionTemplate tx;

    @Autowired(required = false)
    private DistributedLockService lockService;

    private final boolean enabled;
    private final String username;
    private final String managedPassword;
    private final boolean rotateFactoryPassword;

    private final Map<UUID, MeshApSnapshotDto> snapshots = new ConcurrentHashMap<>();
    /** Thời điểm nhận dữ liệu gần nhất từ agent thu thập tại chỗ (AP không đọc trực tiếp từ máy chủ). */
    private final Map<UUID, Instant> agentReceivedAt = new ConcurrentHashMap<>();
    private final java.time.Duration agentStaleAfter;

    /** Trạng thái on/off mới nhất suy ra từ Grandstream GWN Cloud (chỉ on/off, không có telemetry). */
    private final Map<UUID, GwnStatus> gwnStatus = new ConcurrentHashMap<>();
    private record GwnStatus(boolean online, Instant at, String message) {}

    @org.springframework.beans.factory.annotation.Autowired
    public MeshApMonitorService(MeshApClient client,
                                NetworkDeviceRepository deviceRepository,
                                IncidentTicketService incidentTicketService,
                                PlatformTransactionManager transactionManager,
                                @Value("${app.mesh-ap.enabled:false}") boolean enabled,
                                @Value("${app.mesh-ap.username:admin}") String username,
                                @Value("${app.mesh-ap.managed-password:}") String managedPassword,
                                @Value("${app.mesh-ap.rotate-factory-password:true}") boolean rotateFactoryPassword,
                                @Value("${app.mesh-ap.agent-stale-after-ms:300000}") long agentStaleAfterMs) {
        this.client = client;
        this.deviceRepository = deviceRepository;
        this.incidentTicketService = incidentTicketService;
        this.tx = new TransactionTemplate(transactionManager);
        this.enabled = enabled;
        this.username = username;
        this.managedPassword = managedPassword;
        this.rotateFactoryPassword = rotateFactoryPassword;
        this.agentStaleAfter = java.time.Duration.ofMillis(agentStaleAfterMs);
    }

    public MeshApMonitorService(MeshApClient client, NetworkDeviceRepository deviceRepository,
                                IncidentTicketService incidentTicketService, PlatformTransactionManager transactionManager,
                                boolean enabled, String username, String managedPassword, boolean rotateFactoryPassword) {
        this(client, deviceRepository, incidentTicketService, transactionManager, enabled, username, managedPassword,
                rotateFactoryPassword, 300000L);
    }

    /** AP đang được agent tại chỗ báo cáo (dữ liệu còn mới). */
    public boolean isAgentFed(UUID deviceId) {
        Instant at = agentReceivedAt.get(deviceId);
        return at != null && at.isAfter(Instant.now().minus(agentStaleAfter));
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** AP mesh Viettel HomeWiFi (vAP-xxxx) — loại thiết bị module này đọc được. */
    public static boolean isMeshAp(NetworkDevice d) {
        if (d == null) return false;
        String type = d.getDeviceType() == null ? "" : d.getDeviceType().toUpperCase(Locale.ROOT);
        if (!type.equals("ACCESS_POINT") && !type.equals("AP")) return false;
        String model = d.getModel() == null ? "" : d.getModel().toLowerCase(Locale.ROOT);
        String vendor = d.getVendor() == null ? "" : d.getVendor().toLowerCase(Locale.ROOT);
        return model.startsWith("vap") || vendor.contains("viettel");
    }

    /** Nguồn dữ liệu trạng thái của AP để giao diện hiển thị đúng (không coi số liệu tĩnh là trực tiếp). */
    public String monitoringSource(NetworkDevice d) {
        if (!isMeshAp(d)) return SOURCE_NOT_MONITORED;
        UUID id = d.getId();
        GwnStatus g = id != null ? gwnStatus.get(id) : null;
        if (!enabled && (id == null || !agentReceivedAt.containsKey(id))) {
            // Máy chủ không đọc trực tiếp và không có agent -> dùng on/off từ GWN Cloud nếu có
            if (g != null) return g.online() ? SOURCE_GWN_ONLINE : SOURCE_GWN_OFFLINE;
            return SOURCE_NOT_MONITORED;
        }
        MeshApSnapshotDto s = snapshots.get(id);
        if (s == null) {
            if (g != null) return g.online() ? SOURCE_GWN_ONLINE : SOURCE_GWN_OFFLINE;
            return "MESH_PENDING";
        }
        return s.isLive() ? SOURCE_MESH_LIVE : "MESH_" + s.monitoringMode();
    }

    public Optional<MeshApSnapshotDto> cachedSnapshot(UUID deviceId) {
        return Optional.ofNullable(snapshots.get(deviceId));
    }

    /**
     * Tập hợp các địa chỉ MAC (chuẩn hóa 12 ký tự HEX viết hoa) của client đang thật sự kết nối
     * trên toàn bộ các Mesh AP có snapshot live còn hiệu lực.
     */
    public java.util.Set<String> getLiveConnectedClientMacs() {
        java.util.Set<String> macs = new java.util.HashSet<>();
        for (Map.Entry<UUID, MeshApSnapshotDto> entry : snapshots.entrySet()) {
            UUID devId = entry.getKey();
            MeshApSnapshotDto snap = entry.getValue();
            if (snap == null || !snap.isLive()) {
                continue;
            }
            // Bỏ qua snapshot cũ từ agent đã quá hạn stale
            if (agentReceivedAt.containsKey(devId) && !isAgentFed(devId)) {
                continue;
            }
            if (snap.clients() != null) {
                for (MeshApSnapshotDto.Client c : snap.clients()) {
                    if (c != null && StringUtils.hasText(c.mac())) {
                        macs.add(c.mac().replaceAll("[^A-Fa-f0-9]", "").toUpperCase(Locale.ROOT));
                    }
                }
            }
        }
        return macs;
    }

    /**
     * Lấy ảnh chụp trạng thái mesh; {@code refresh=true} đọc lại ngay từ thiết bị.
     */
    public MeshApSnapshotDto getSnapshot(NetworkDevice device, boolean refresh) {
        if (!enabled || agentReceivedAt.containsKey(device.getId())) {
            MeshApSnapshotDto fromAgent = agentReceivedAt.containsKey(device.getId()) ? snapshots.get(device.getId()) : null;
            if (fromAgent != null) return fromAgent;
            GwnStatus g = gwnStatus.get(device.getId());
            if (g != null) {
                return MeshApSnapshotDto.status(device.getId(), device.getIpAddress(),
                        g.online() ? SOURCE_GWN_ONLINE : SOURCE_GWN_OFFLINE, g.message(),
                        g.online() ? g.at() : null);
            }
            return MeshApSnapshotDto.status(device.getId(), device.getIpAddress(), "DISABLED",
                    "Máy chủ này chưa bật giám sát mesh trực tiếp (cần đường mạng VPN/LAN tới điểm phát và app.mesh-ap.enabled=true).",
                    null);
        }
        MeshApSnapshotDto cached = snapshots.get(device.getId());
        if (!refresh && cached != null) return cached;
        return refresh(device);
    }

    /**
     * Đọc thiết bị và cập nhật bản ghi network_devices (trạng thái, firmware, uptime, RAM).
     * Kết nối mạng chạy ngoài transaction; chỉ phần ghi DB nằm trong transaction ngắn.
     */
    public MeshApSnapshotDto refresh(NetworkDevice device) {
        UUID id = device.getId();
        String host = device.getIpAddress();
        MeshApSnapshotDto previous = snapshots.get(id);
        Instant lastSuccess = previous != null ? previous.lastSuccessAt() : null;

        if (!StringUtils.hasText(host)) {
            MeshApSnapshotDto s = MeshApSnapshotDto.status(id, null, "NOT_CONFIGURED",
                    "Thiết bị chưa khai báo địa chỉ IP quản trị", lastSuccess);
            snapshots.put(id, s);
            return s;
        }

        String h = host.trim();
        MeshApSnapshotDto snapshot;
        String credentialState = device.getMeshCredentialState();
        boolean rotated = false;
        try {
            LoginResult login = loginWithKnownPasswords(device, h);
            snapshot = login.snapshot();
            credentialState = login.state();
            if (NetworkDevice.CRED_FACTORY.equals(credentialState) && canRotate()) {
                rotated = rotateToManaged(device, h);
                if (rotated) credentialState = NetworkDevice.CRED_MANAGED;
            }
            snapshot = snapshot.withDevice(id, h).withCredentialState(credentialState);
        } catch (MeshApException e) {
            String mode = switch (e.getKind()) {
                case UNREACHABLE -> "UNREACHABLE";
                case AUTH_FAILED -> "AUTH_FAILED";
                default -> "ERROR";
            };
            client.forgetSession(h);
            snapshot = MeshApSnapshotDto.status(id, h, mode, e.getMessage(), lastSuccess);
            log.warn("[MeshAp] {} ({}) -> {}: {}", device.getMacAddress(), h, mode, e.getMessage());
        } catch (RuntimeException e) {
            snapshot = MeshApSnapshotDto.status(id, h, "ERROR", e.getMessage(), lastSuccess);
            log.warn("[MeshAp] {} ({}) lỗi không mong đợi", device.getMacAddress(), h, e);
        }

        final String finalState = credentialState;
        final boolean finalRotated = rotated;
        snapshots.put(id, snapshot);
        final MeshApSnapshotDto result = snapshot;
        tx.executeWithoutResult(status -> applyToDevice(id, result, finalState, finalRotated));
        return snapshot;
    }

    private void applyToDevice(UUID id, MeshApSnapshotDto s, String credentialState, boolean rotated) {
        NetworkDevice dev = deviceRepository.findById(id).orElse(null);
        if (dev == null) return;
        String oldStatus = dev.getStatus();
        if (s.isLive() && credentialState != null) dev.setMeshCredentialState(credentialState);
        if (rotated) dev.setMeshPasswordRotatedAt(Instant.now());

        if (s.isLive()) {
            dev.setStatus("ONLINE");
            dev.setLastSeenAt(s.fetchedAt());
            if (StringUtils.hasText(s.firmwareVersion())) dev.setFirmwareVersion(s.firmwareVersion());
            if (StringUtils.hasText(s.model())) dev.setModel(s.model());
            if (s.uptimeSeconds() != null) dev.setUptimeSeconds(s.uptimeSeconds());
            if (s.memoryUsagePercent() != null) dev.setMemoryUsagePercent(s.memoryUsagePercent());
        } else if ("UNREACHABLE".equals(s.monitoringMode())) {
            dev.setStatus("OFFLINE");
        } else if ("AUTH_FAILED".equals(s.monitoringMode()) || "ERROR".equals(s.monitoringMode())) {
            // Thiết bị còn phản hồi nhưng không đọc được dữ liệu
            dev.setStatus("DEGRADED");
        } else {
            return;
        }
        deviceRepository.save(dev);

        if ("OFFLINE".equals(dev.getStatus()) && !"OFFLINE".equalsIgnoreCase(oldStatus)) {
            String locName = dev.getLocation() != null ? dev.getLocation().getName() : "Chưa gán điểm";
            incidentTicketService.recordDeviceFailureIncident(
                    dev.getLocation() != null ? dev.getLocation().getId() : null,
                    dev.getId(),
                    (dev.getModel() != null ? dev.getModel() : "Mesh AP") + " - " + locName,
                    dev.getMacAddress(),
                    "Mesh AP mất kết nối: " + s.message());
        } else if ("ONLINE".equals(dev.getStatus()) && "OFFLINE".equalsIgnoreCase(oldStatus)) {
            incidentTicketService.resolveDeviceRecoveredIncidents(dev.getId(),
                    "Mesh AP đã đọc được trực tiếp trở lại (ONLINE) — tự động đóng phiếu.");
        }
    }

    /**
     * Nhận on/off của mesh suy ra từ Grandstream GWN Cloud (endpoint client/info): mesh để IP tĩnh
     * vẫn hiện như client nối cổng LAN của GWN7002 -> thấy = ONLINE, không thấy = OFFLINE.
     * Dùng khi máy chủ không đọc trực tiếp được mesh và không có agent tại chỗ. Nếu đang có agent
     * (dữ liệu giàu hơn), bỏ qua để agent quyết định.
     */
    public void ingestGwnStatus(NetworkDevice device, boolean online, String message) {
        UUID id = device.getId();
        if (id == null || isAgentFed(id)) return;
        Instant now = Instant.now();
        GwnStatus prev = gwnStatus.get(id);
        String targetStatus = online ? "ONLINE" : "OFFLINE";
        boolean unchangedRecently = prev != null
                && prev.online() == online
                && targetStatus.equalsIgnoreCase(device.getStatus())
                && prev.at().plusSeconds(600).isAfter(now);
        gwnStatus.put(id, new GwnStatus(online, now, message));
        if (unchangedRecently) {
            return;
        }
        tx.executeWithoutResult(st -> applyGwnStatusToDevice(id, online, message));
    }

    private void applyGwnStatusToDevice(UUID id, boolean online, String message) {
        NetworkDevice dev = deviceRepository.findById(id).orElse(null);
        if (dev == null || isAgentFed(id)) return;
        String oldStatus = dev.getStatus();
        if (online) {
            dev.setStatus("ONLINE");
            dev.setLastSeenAt(Instant.now());
        } else {
            dev.setStatus("OFFLINE");
        }
        deviceRepository.save(dev);
        if ("OFFLINE".equals(dev.getStatus()) && !"OFFLINE".equalsIgnoreCase(oldStatus)) {
            String locName = dev.getLocation() != null ? dev.getLocation().getName() : "Nhà văn hóa";
            incidentTicketService.recordDeviceFailureIncident(
                    dev.getLocation() != null ? dev.getLocation().getId() : null,
                    dev.getId(),
                    (dev.getModel() != null ? dev.getModel() : "Mesh AP") + " - " + locName,
                    dev.getMacAddress(),
                    "Mesh AP không còn thấy trên Grandstream GWN Cloud: " + message);
        } else if ("ONLINE".equals(dev.getStatus()) && "OFFLINE".equalsIgnoreCase(oldStatus)) {
            incidentTicketService.resolveDeviceRecoveredIncidents(dev.getId(),
                    "Mesh AP đã xuất hiện trở lại trên Grandstream GWN Cloud (ONLINE) — tự động đóng phiếu.");
        }
    }

    private record LoginResult(MeshApSnapshotDto snapshot, String state) {}

    private boolean canRotate() {
        return rotateFactoryPassword && StringUtils.hasText(managedPassword);
    }

    /**
     * Thử mật khẩu theo thứ tự hợp lý: thiết bị đã đổi -> mật khẩu quản lý trước, S/N sau;
     * thiết bị mới -> S/N trước, mật khẩu quản lý sau (phòng trường hợp đã được đổi tay khi lắp đặt).
     */
    private LoginResult loginWithKnownPasswords(NetworkDevice device, String host) throws MeshApException {
        String serial = device.getSerialNumber();
        boolean hasManaged = StringUtils.hasText(managedPassword);
        boolean managedFirst = NetworkDevice.CRED_MANAGED.equals(device.getMeshCredentialState()) && hasManaged;

        java.util.List<String[]> attempts = new java.util.ArrayList<>();
        if (managedFirst) attempts.add(new String[]{managedPassword, NetworkDevice.CRED_MANAGED});
        if (StringUtils.hasText(serial)) attempts.add(new String[]{serial, NetworkDevice.CRED_FACTORY});
        if (!managedFirst && hasManaged) attempts.add(new String[]{managedPassword, NetworkDevice.CRED_MANAGED});
        if (attempts.isEmpty()) {
            throw new MeshApException(MeshApException.Kind.AUTH_FAILED, "Thiết bị chưa có S/N để đăng nhập lần đầu");
        }

        MeshApException last = null;
        for (String[] a : attempts) {
            try {
                MeshApSnapshotDto snap = client.fetchSnapshot(host, username, a[0]);
                return new LoginResult(snap, a[1]);
            } catch (MeshApException e) {
                if (e.getKind() != MeshApException.Kind.AUTH_FAILED) throw e;
                client.forgetSession(host);
                last = e;
            }
        }
        throw new MeshApException(MeshApException.Kind.AUTH_FAILED,
                "Thiết bị từ chối cả S/N lẫn mật khẩu quản lý chung — kiểm tra S/N đã import hoặc mật khẩu đã bị đổi tay",
                last);
    }

    /** Đổi mật khẩu gốc (S/N in trên nhãn) sang mật khẩu quản lý chung, rồi đăng nhập lại để xác nhận. */
    private boolean rotateToManaged(NetworkDevice device, String host) {
        try {
            client.changePassword(host, username, managedPassword);
            client.fetchSnapshot(host, username, managedPassword);
            log.info("[MeshAp] {} ({}) đã đổi mật khẩu gốc sang mật khẩu quản lý chung", device.getMacAddress(), host);
            return true;
        } catch (MeshApException e) {
            client.forgetSession(host);
            log.error("[MeshAp] {} ({}) đổi mật khẩu quản lý thất bại: {}", device.getMacAddress(), host, e.getMessage());
            return false;
        }
    }

    /** Quét định kỳ toàn bộ mesh AP (mặc định mỗi 60 giây). */
    @Scheduled(fixedDelayString = "${app.mesh-ap.poll-interval-ms:60000}", initialDelay = 20000)
    public void pollAll() {
        if (!enabled) return;
        if (lockService != null) {
            lockService.runWithLock("scheduler:mesh-ap-poll", Duration.ofSeconds(50), this::doPollAll);
        } else {
            doPollAll();
        }
    }

    private void doPollAll() {
        List<NetworkDevice> aps = deviceRepository.findAccessPoints().stream()
                .filter(MeshApMonitorService::isMeshAp)
                .filter(d -> !"DECOMMISSIONED".equalsIgnoreCase(d.getStatus()))
                .filter(d -> !isAgentFed(d.getId()))
                .toList();
        int live = 0;
        for (NetworkDevice ap : aps) {
            if (refresh(ap).isLive()) live++;
        }
        log.info("[MeshAp] Quét {} mesh AP: {} đọc được, {} lỗi/mất kết nối", aps.size(), live, aps.size() - live);
    }

    // ------------------------------------------------------------------------------------------
    // Agent thu thập tại chỗ: máy trong LAN điểm phát đọc mesh rồi đẩy lên (máy chủ không vào được LAN).

    /** Danh sách mesh AP có IP quản trị để agent biết cần đọc thiết bị nào. */
    public List<NetworkDevice> agentTargets() {
        return deviceRepository.findAccessPoints().stream()
                .filter(MeshApMonitorService::isMeshAp)
                .filter(d -> !"DECOMMISSIONED".equalsIgnoreCase(d.getStatus()))
                .filter(d -> StringUtils.hasText(d.getIpAddress()))
                .toList();
    }

    /** Nhận ảnh chụp do agent gửi lên và cập nhật thiết bị như khi máy chủ tự đọc. */
    public MeshApSnapshotDto ingestFromAgent(NetworkDevice device, MeshApSnapshotDto snapshot) {
        UUID id = device.getId();
        MeshApSnapshotDto previous = snapshots.get(id);
        MeshApSnapshotDto s = snapshot;
        if (!s.isLive() && s.lastSuccessAt() == null && previous != null && previous.lastSuccessAt() != null) {
            s = MeshApSnapshotDto.status(id, s.host(), s.monitoringMode(), s.message(), previous.lastSuccessAt());
        }
        s = s.withDevice(id, s.host() != null ? s.host() : device.getIpAddress())
                .withCredentialState(device.getMeshCredentialState());
        snapshots.put(id, s);
        agentReceivedAt.put(id, Instant.now());
        final MeshApSnapshotDto result = s;
        tx.executeWithoutResult(st -> applyToDevice(id, result, null, false));
        return s;
    }

    /** Agent ngừng gửi quá lâu -> coi như mất kết nối (agent hoặc đường truyền điểm phát gặp sự cố). */
    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void expireAgentSnapshots() {
        Instant limit = Instant.now().minus(agentStaleAfter);
        agentReceivedAt.forEach((id, at) -> {
            if (at.isAfter(limit)) return;
            MeshApSnapshotDto prev = snapshots.get(id);
            if (prev != null && "UNREACHABLE".equals(prev.monitoringMode())) return;
            MeshApSnapshotDto s = MeshApSnapshotDto.status(id, prev != null ? prev.host() : null, "UNREACHABLE",
                    "Không nhận được dữ liệu từ agent tại điểm phát quá " + agentStaleAfter.toMinutes() + " phút",
                    prev != null ? prev.lastSuccessAt() : null);
            snapshots.put(id, s);
            tx.executeWithoutResult(st -> applyToDevice(id, s, null, false));
        });
    }
}
