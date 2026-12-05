package com.wificaptive.gateway.radius;

import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.service.AccessLogRetentionService;
import com.wificaptive.sessions.entity.GuestSession;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.tinyradius.packet.AccessRequest;
import org.tinyradius.packet.AccountingRequest;
import org.tinyradius.packet.RadiusPacket;
import org.tinyradius.util.RadiusException;
import org.tinyradius.util.RadiusServer;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Embedded RADIUS Server (RFC 2865 / RFC 2866) built directly into Spring Boot.
 *
 * Optimizations for 50,000+ CCU:
 * - Cache-aside Redis lookup (radius:mac:{cleanMac}) eliminates DB hits on repeated/roaming Access-Requests.
 * - DB fallback uses indexed IN (:macCandidates) query against idx_sessions_mac (no UPPER/REPLACE full scan).
 * - Non-blocking Accounting-Request queue (UDP 1813 Stop & Interim-Update) flushes in batches every 3s,
 *   reducing dependence on polling GWN Cloud client/info for session traffic & closure.
 */
@Component
public class EmbeddedRadiusServer {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedRadiusServer.class);
    private static final String REDIS_RADIUS_PREFIX = "radius:mac:";
    private static final int ACCT_BATCH_SIZE = 200;
    private static final long NEGATIVE_AUTH_TTL_SECONDS = 5L;
    private static final int MAX_NEGATIVE_AUTH_CACHE = 20_000;

    private final GuestSessionRepository sessionRepository;
    private final BlockingQueue<AccountingEvent> accountingQueue = new LinkedBlockingQueue<>(20000);
    private final Map<String, Instant> negativeAuthCache = new java.util.concurrent.ConcurrentHashMap<>();

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    @Autowired(required = false)
    private AccessLogRetentionService accessLogRetentionService;

    @Value("${app.radius.enabled:${app.gateway.radius.enabled:${app.mesh-ap.radius.enabled:true}}}")
    private boolean radiusEnabled;

    @Value("${app.radius.port:${app.gateway.radius.port:${app.mesh-ap.radius.port:1812}}}")
    private int radiusAuthPort;

    @Value("${app.radius.acct-port:${app.gateway.radius.acct-port:${app.mesh-ap.radius.acct-port:1813}}}")
    private int radiusAcctPort;

    @Value("${app.radius.shared-secret:${app.gateway.radius.shared-secret:${app.mesh-ap.radius.shared-secret:HaiPhongSecret@2026}}}")
    private String sharedSecret;

    private InternalRadiusServer server;

    public EmbeddedRadiusServer(GuestSessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    private record AccountingEvent(
            String cleanMac,
            int statusType,
            long inputOctets,
            long outputOctets,
            Instant receivedAt
    ) {}

    @PostConstruct
    public void start() {
        if (!radiusEnabled) {
            log.info("[Embedded RADIUS] Server is disabled by configuration (app.gateway.radius.enabled=false).");
            return;
        }

        try {
            server = new InternalRadiusServer();
            server.setAuthPort(radiusAuthPort);
            server.setAcctPort(radiusAcctPort);
            server.start(true, true);
            log.info("==================================================================");
            log.info("[Embedded RADIUS] Server STARTED on UDP Auth Port {}, Acct Port {}", radiusAuthPort, radiusAcctPort);
            log.info("[Embedded RADIUS] Shared Secret configured (Length: {} chars)", sharedSecret != null ? sharedSecret.length() : 0);
            log.info("==================================================================");
        } catch (Exception e) {
            log.error("[Embedded RADIUS] Failed to start RADIUS Server on UDP port {}: {}", radiusAuthPort, e.getMessage(), e);
        }
    }

    @PreDestroy
    public void stop() {
        flushAccountingQueue();
        if (server != null) {
            try {
                server.stop();
                log.info("[Embedded RADIUS] Server STOPPED successfully.");
            } catch (Exception e) {
                log.warn("[Embedded RADIUS] Error stopping RADIUS server: {}", e.getMessage());
            }
        }
    }

    public boolean isRunning() {
        return server != null;
    }

    /**
     * Đẩy trạng thái phiên vừa cấp quyền vào Redis để RADIUS UDP 1812 đọc tức thì (~0.2ms) không qua PostgreSQL.
     */
    public void cacheAuthorizedSession(String macAddress, Instant expiresAt) {
        String cleanMac = normalizeCleanMac(macAddress);
        if (cleanMac.length() == 12) {
            negativeAuthCache.remove(cleanMac);
        }
        if (redisTemplate == null || !StringUtils.hasText(macAddress)) return;
        if (cleanMac.length() != 12) return;
        Instant now = Instant.now();
        long ttlSeconds = (expiresAt != null && expiresAt.isAfter(now))
                ? Math.max(60L, Duration.between(now, expiresAt).getSeconds())
                : 7200L;
        long expEpoch = expiresAt != null ? expiresAt.getEpochSecond() : now.plusSeconds(ttlSeconds).getEpochSecond();
        try {
            redisTemplate.opsForValue().set(
                    REDIS_RADIUS_PREFIX + cleanMac,
                    String.valueOf(expEpoch),
                    Duration.ofSeconds(ttlSeconds)
            );
        } catch (Exception e) {
            log.debug("[Embedded RADIUS] Could not cache MAC {} in Redis: {}", cleanMac, e.getMessage());
        }
    }

    public void evictCachedSession(String macAddress) {
        if (redisTemplate == null || !StringUtils.hasText(macAddress)) return;
        String cleanMac = normalizeCleanMac(macAddress);
        if (cleanMac.length() != 12) return;
        try {
            redisTemplate.delete(REDIS_RADIUS_PREFIX + cleanMac);
        } catch (Exception ignored) {}
    }

    /**
     * Xả hàng đợi RADIUS Accounting (Interim-Update & Stop) theo lô mỗi 3 giây.
     */
    @Scheduled(fixedDelay = 3000)
    public void flushAccountingQueue() {
        if (accountingQueue.isEmpty()) {
            return;
        }
        List<AccountingEvent> events = new ArrayList<>(ACCT_BATCH_SIZE);
        accountingQueue.drainTo(events, ACCT_BATCH_SIZE);
        if (events.isEmpty()) {
            return;
        }

        try {
            Set<String> candidates = new LinkedHashSet<>();
            Map<String, AccountingEvent> latestByMac = new HashMap<>();
            for (AccountingEvent ev : events) {
                if (ev.cleanMac().length() != 12) continue;
                candidates.addAll(buildMacCandidates(ev.cleanMac()));
                latestByMac.merge(ev.cleanMac(), ev, (a, b) -> b);
            }
            if (candidates.isEmpty()) return;

            List<GuestSession> sessions = sessionRepository.findAuthorizedByMacCandidates(candidates);
            if (sessions == null || sessions.isEmpty()) return;

            List<GuestSession> modified = new ArrayList<>();
            List<AccessLogRetention> completions = new ArrayList<>();

            for (GuestSession session : sessions) {
                String cleanMac = normalizeCleanMac(session.getMacAddress());
                AccountingEvent ev = latestByMac.get(cleanMac);
                if (ev == null) continue;

                boolean dirty = false;
                if (ev.outputOctets() > 0 && (session.getBytesDownloaded() == null || ev.outputOctets() > session.getBytesDownloaded())) {
                    session.setBytesDownloaded(ev.outputOctets());
                    dirty = true;
                }
                if (ev.inputOctets() > 0 && (session.getBytesUploaded() == null || ev.inputOctets() > session.getBytesUploaded())) {
                    session.setBytesUploaded(ev.inputOctets());
                    dirty = true;
                }

                if (ev.statusType() == AccountingRequest.ACCT_STATUS_TYPE_STOP) {
                    session.setStatus(SessionStatus.EXPIRED);
                    session.setRevokedAt(ev.receivedAt());
                    if (!StringUtils.hasText(session.getRevokeReason())) {
                        session.setRevokeReason("Thiết bị ngắt kết nối (RADIUS Accounting Stop)");
                    }
                    evictCachedSession(cleanMac);
                    dirty = true;

                    if (accessLogRetentionService != null) {
                        Instant start = session.getAuthorizedAt() != null ? session.getAuthorizedAt() : session.getCreatedAt();
                        long duration = start != null ? Math.max(0L, ev.receivedAt().getEpochSecond() - start.getEpochSecond()) : 0L;
                        completions.add(accessLogRetentionService.buildRetentionRecord(
                                session.getId(),
                                session.getSessionToken(),
                                session.getMacAddress(),
                                session.getIpAddress(),
                                session.getLocation() != null ? session.getLocation().getId() : null,
                                session.getLocation() != null ? session.getLocation().getName() : null,
                                session.getGuestContact(),
                                start,
                                ev.receivedAt(),
                                duration,
                                session.getBytesDownloaded(),
                                session.getBytesUploaded(),
                                "RADIUS_ACCT_STOP"
                        ));
                    }
                }

                if (dirty) {
                    modified.add(session);
                }
            }

            if (!modified.isEmpty()) {
                sessionRepository.saveAll(modified);
            }
            if (!completions.isEmpty() && accessLogRetentionService != null) {
                accessLogRetentionService.recordSessionCompletionsBatch(completions);
            }
        } catch (Exception e) {
            log.warn("[Embedded RADIUS] Failed flushing accounting batch: {}", e.getMessage());
        }
    }

    static String normalizeCleanMac(String raw) {
        if (raw == null) return "";
        String cleanUser = raw.trim();
        if (cleanUser.contains("@")) {
            cleanUser = cleanUser.substring(0, cleanUser.indexOf('@'));
        }
        return cleanUser.replaceAll("[^0-9A-Fa-f]", "").toLowerCase(Locale.ROOT);
    }

    /**
     * Sinh các biến thể MAC chuẩn để truy vấn IN (:macCandidates) dùng đúng B-Tree index idx_sessions_mac.
     */
    static List<String> buildMacCandidates(String cleanMac12) {
        if (cleanMac12 == null || cleanMac12.length() != 12) {
            return cleanMac12 != null ? List.of(cleanMac12) : List.of();
        }
        String lower = cleanMac12.toLowerCase(Locale.ROOT);
        String upper = cleanMac12.toUpperCase(Locale.ROOT);
        String colonLower = String.format("%s:%s:%s:%s:%s:%s",
                lower.substring(0, 2), lower.substring(2, 4), lower.substring(4, 6),
                lower.substring(6, 8), lower.substring(8, 10), lower.substring(10, 12));
        String colonUpper = colonLower.toUpperCase(Locale.ROOT);
        String dashLower = colonLower.replace(':', '-');
        String dashUpper = colonUpper.replace(':', '-');
        return List.of(colonLower, colonUpper, dashLower, dashUpper, lower, upper);
    }

    private CachedRadiusAuth readFromRedis(String cleanMac, Instant now) {
        if (redisTemplate == null || cleanMac.length() != 12) return null;
        try {
            String val = redisTemplate.opsForValue().get(REDIS_RADIUS_PREFIX + cleanMac);
            if (!StringUtils.hasText(val)) return null;
            int sep = val.indexOf('|');
            long expEpoch = Long.parseLong(sep >= 0 ? val.substring(0, sep) : val);
            long remaining = expEpoch - now.getEpochSecond();
            if (remaining <= 0) return null;
            return new CachedRadiusAuth((int) remaining);
        } catch (Exception e) {
            return null;
        }
    }

    private record CachedRadiusAuth(int timeoutSeconds) {}

    private class InternalRadiusServer extends RadiusServer {

        @Override
        public String getSharedSecret(InetSocketAddress client) {
            return sharedSecret;
        }

        @Override
        public String getUserPassword(String userName) {
            return null;
        }

        @Override
        public RadiusPacket accessRequestReceived(AccessRequest request, InetSocketAddress client) throws RadiusException {
            String rawUserName = request.getUserName();
            String rawPassword = request.getUserPassword();
            String clientIp = client != null && client.getAddress() != null ? client.getAddress().getHostAddress() : "unknown";

            log.debug("[Embedded RADIUS] Access-Request from {}: User-Name='{}'", clientIp, rawUserName);

            if (rawUserName == null || rawUserName.isBlank()) {
                return new RadiusPacket(RadiusPacket.ACCESS_REJECT, request.getPacketIdentifier());
            }

            String cleanMac = normalizeCleanMac(rawUserName);
            Instant now = Instant.now();

            int sessionTimeoutSeconds = 7200;
            boolean authorized = false;

            // 1. Fast-path Redis cache (~0.2ms, 0 PostgreSQL queries)
            CachedRadiusAuth cached = readFromRedis(cleanMac, now);
            if (cached != null) {
                sessionTimeoutSeconds = cached.timeoutSeconds();
                authorized = true;
            } else {
                Instant negUntil = cleanMac.length() == 12 ? negativeAuthCache.get(cleanMac) : null;
                if (negUntil != null && negUntil.isAfter(now)) {
                    log.debug("[Embedded RADIUS] Rejecting Access-Request for '{}' (negative auth cache hit).", rawUserName);
                    return new RadiusPacket(RadiusPacket.ACCESS_REJECT, request.getPacketIdentifier());
                }

                Optional<GuestSession> matchedSession = Optional.empty();
                try {
                    if (rawPassword != null && rawPassword.startsWith("sess_")) {
                        matchedSession = sessionRepository.findBySessionToken(rawPassword.trim())
                                .filter(s -> s.getStatus() == SessionStatus.AUTHORIZED
                                        && (s.getExpiresAt() == null || s.getExpiresAt().isAfter(now)));
                    }
                    if (matchedSession.isEmpty() && cleanMac.length() == 12) {
                        List<GuestSession> activeSessions = sessionRepository.findActiveAuthorizedByMacCandidates(
                                buildMacCandidates(cleanMac), now);
                        if (!activeSessions.isEmpty()) {
                            matchedSession = Optional.of(activeSessions.get(0));
                        }
                    }

                    if (matchedSession.isPresent()) {
                        GuestSession session = matchedSession.get();
                        if (session.getExpiresAt() != null && session.getExpiresAt().isAfter(now)) {
                            sessionTimeoutSeconds = (int) Duration.between(now, session.getExpiresAt()).getSeconds();
                        }
                        cacheAuthorizedSession(session.getMacAddress(), session.getExpiresAt());
                        authorized = true;
                    } else if (!cleanMac.matches("^[0-9a-f]{12}$")) {
                        log.warn("[Embedded RADIUS] Rejecting Access-Request for '{}': invalid MAC format.", rawUserName);
                        return new RadiusPacket(RadiusPacket.ACCESS_REJECT, request.getPacketIdentifier());
                    } else {
                        if (negativeAuthCache.size() >= MAX_NEGATIVE_AUTH_CACHE) {
                            negativeAuthCache.entrySet().removeIf(e -> !e.getValue().isAfter(now));
                            if (negativeAuthCache.size() >= MAX_NEGATIVE_AUTH_CACHE) {
                                negativeAuthCache.clear();
                            }
                        }
                        negativeAuthCache.put(cleanMac, now.plusSeconds(NEGATIVE_AUTH_TTL_SECONDS));
                        log.debug("[Embedded RADIUS] Rejecting Access-Request for '{}': no active authorized session.", rawUserName);
                        return new RadiusPacket(RadiusPacket.ACCESS_REJECT, request.getPacketIdentifier());
                    }
                } catch (Exception e) {
                    log.warn("[Embedded RADIUS] Error evaluating session for '{}', failing closed: {}", rawUserName, e.getMessage());
                    return new RadiusPacket(RadiusPacket.ACCESS_REJECT, request.getPacketIdentifier());
                }
            }

            if (!authorized) {
                return new RadiusPacket(RadiusPacket.ACCESS_REJECT, request.getPacketIdentifier());
            }

            RadiusPacket response = new RadiusPacket(RadiusPacket.ACCESS_ACCEPT, request.getPacketIdentifier());
            response.addAttribute("Session-Timeout", String.valueOf(Math.max(sessionTimeoutSeconds, 60)));
            response.addAttribute("Idle-Timeout", "1800");
            response.addAttribute("Acct-Interim-Interval", "300");
            response.addAttribute("Reply-Message", "Haiphong GovTech Wi-Fi Access Granted");

            log.debug("[Embedded RADIUS] Sent Access-Accept for User-Name='{}' (Session-Timeout={}s)",
                    rawUserName, sessionTimeoutSeconds);

            return response;
        }

        @Override
        public RadiusPacket accountingRequestReceived(AccountingRequest request, InetSocketAddress client) throws RadiusException {
            try {
                String rawUser = request.getAttributeValue("User-Name");
                String userOrStation = StringUtils.hasText(rawUser)
                        ? rawUser
                        : request.getAttributeValue("Calling-Station-Id");
                String cleanMac = normalizeCleanMac(userOrStation);
                int statusType = request.getAcctStatusType();
                if (cleanMac.length() == 12 &&
                        (statusType == AccountingRequest.ACCT_STATUS_TYPE_INTERIM_UPDATE
                                || statusType == AccountingRequest.ACCT_STATUS_TYPE_STOP)) {
                    long inOctets = parseLongSafe(request.getAttributeValue("Acct-Input-Octets"));
                    long outOctets = parseLongSafe(request.getAttributeValue("Acct-Output-Octets"));
                    accountingQueue.offer(new AccountingEvent(cleanMac, statusType, inOctets, outOctets, Instant.now()));
                }
            } catch (Exception e) {
                log.debug("[Embedded RADIUS] Ignored malformed accounting packet: {}", e.getMessage());
            }
            return new RadiusPacket(RadiusPacket.ACCOUNTING_RESPONSE, request.getPacketIdentifier());
        }

        private long parseLongSafe(String raw) {
            if (!StringUtils.hasText(raw)) return 0L;
            try {
                return Long.parseLong(raw.trim());
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
    }
}
