package com.wificaptive.portal.service;

import com.wificaptive.audit.entity.AuditAction;
import com.wificaptive.audit.service.AuditService;
import com.wificaptive.common.exception.BadRequestException;
import com.wificaptive.common.exception.GatewayException;
import com.wificaptive.common.exception.ResourceNotFoundException;
import com.wificaptive.devices.entity.Device;
import com.wificaptive.devices.service.DeviceService;
import com.wificaptive.gateway.adapter.GatewayAdapter;
import com.wificaptive.gateway.dto.GatewayAuthResult;
import com.wificaptive.locations.dto.LocationDto;
import com.wificaptive.locations.entity.WifiLocation;
import com.wificaptive.locations.repository.WifiLocationRepository;
import com.wificaptive.portal.dto.GuestLoginRequest;
import com.wificaptive.portal.dto.GuestLoginResponse;
import com.wificaptive.portal.dto.GuestSessionStatusResponse;
import com.wificaptive.portal.dto.PortalInitResponse;
import com.wificaptive.sessions.entity.GuestSession;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class PortalService {

    private static final Logger log = LoggerFactory.getLogger(PortalService.class);
    private static final Pattern MAC_PATTERN = Pattern.compile("^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$");

    private final WifiLocationRepository locationRepository;
    private final GuestSessionRepository sessionRepository;
    private final DeviceService deviceService;
    private final GatewayAdapter gatewayAdapter;
    private final AuditService auditService;
    private final com.wificaptive.campaigns.service.CampaignService campaignService;
    private final com.wificaptive.surveys.service.SurveyService surveyService;
    private final com.wificaptive.verification.service.OtpVerificationService otpVerificationService;
    private final com.wificaptive.portal.template.service.PortalTemplateService portalTemplateService;
    private final com.wificaptive.network.service.MacBlacklistService macBlacklistService;
    private final com.wificaptive.devices.repository.NetworkDeviceRepository networkDeviceRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.wificaptive.gateway.radius.EmbeddedRadiusServer embeddedRadiusServer;

    @org.springframework.beans.factory.annotation.Value("${app.gateway.gwn-cloud.async-bypass-on-login:false}")
    private boolean asyncBypassOnLogin = false;

    @org.springframework.beans.factory.annotation.Value("${app.gateway.gwn-cloud.bypass-on-login:true}")
    private boolean bypassOnLogin = true;

    private record CachedRouterInfo(String routerMac, String gwnNetworkId, Instant expiresAt) {
        boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    private final java.util.Map<UUID, CachedRouterInfo> primaryRouterCache = new java.util.concurrent.ConcurrentHashMap<>();

    private final java.util.concurrent.ExecutorService gatewayAsyncExecutor = new java.util.concurrent.ThreadPoolExecutor(
            4, 16, 60L, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(5000),
            r -> {
                Thread t = new Thread(r, "gwn-async-bypass");
                t.setDaemon(true);
                return t;
            },
            new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy()
    );

    // 1. In-memory cache for infrastructure MACs (AP/Router/Gateway/Switch) - Eliminates 8,000 findAll() scan on every hit
    private final java.util.Set<String> infraMacCache = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile Instant lastInfraMacRefresh = Instant.EPOCH;
    private static final long INFRA_MAC_CACHE_TTL_MINUTES = 15;

    // 2. In-memory cache for location base metadata (Location, Campaign, Survey, Template) - Eliminates 6 DB queries per hit
    private final java.util.Map<String, CachedLocationPortalData> portalDataCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, Object> portalLoadLocks = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long PORTAL_CACHE_TTL_MINUTES = 10;

    private record CachedLocationEntity(WifiLocation location, Instant expiresAt) {}
    private final java.util.Map<String, CachedLocationEntity> locationBySlugCache = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long LOCATION_SLUG_CACHE_TTL_SECONDS = 120;

    private static class CachedLocationPortalData {
        final LocationDto locationDto;
        final com.wificaptive.campaigns.dto.CampaignDto activeCampaign;
        final com.wificaptive.surveys.dto.SurveyDto activeSurvey;
        final com.wificaptive.portal.template.dto.PortalTemplateDto portalTemplate;
        final Instant expiresAt;

        CachedLocationPortalData(
                LocationDto locationDto,
                com.wificaptive.campaigns.dto.CampaignDto activeCampaign,
                com.wificaptive.surveys.dto.SurveyDto activeSurvey,
                com.wificaptive.portal.template.dto.PortalTemplateDto portalTemplate,
                Instant expiresAt) {
            this.locationDto = locationDto;
            this.activeCampaign = activeCampaign;
            this.activeSurvey = activeSurvey;
            this.portalTemplate = portalTemplate;
            this.expiresAt = expiresAt;
        }

        boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PortalService(
            WifiLocationRepository locationRepository,
            GuestSessionRepository sessionRepository,
            DeviceService deviceService,
            GatewayAdapter gatewayAdapter,
            AuditService auditService,
            com.wificaptive.campaigns.service.CampaignService campaignService,
            com.wificaptive.surveys.service.SurveyService surveyService,
            com.wificaptive.verification.service.OtpVerificationService otpVerificationService,
            com.wificaptive.portal.template.service.PortalTemplateService portalTemplateService,
            com.wificaptive.network.service.MacBlacklistService macBlacklistService,
            com.wificaptive.devices.repository.NetworkDeviceRepository networkDeviceRepository) {
        this.locationRepository = locationRepository;
        this.sessionRepository = sessionRepository;
        this.deviceService = deviceService;
        this.gatewayAdapter = gatewayAdapter;
        this.auditService = auditService;
        this.campaignService = campaignService;
        this.surveyService = surveyService;
        this.otpVerificationService = otpVerificationService;
        this.portalTemplateService = portalTemplateService;
        this.macBlacklistService = macBlacklistService;
        this.networkDeviceRepository = networkDeviceRepository;
    }

    public PortalService(
            WifiLocationRepository locationRepository,
            GuestSessionRepository sessionRepository,
            DeviceService deviceService,
            GatewayAdapter gatewayAdapter,
            AuditService auditService,
            com.wificaptive.campaigns.service.CampaignService campaignService,
            com.wificaptive.surveys.service.SurveyService surveyService,
            com.wificaptive.verification.service.OtpVerificationService otpVerificationService,
            com.wificaptive.portal.template.service.PortalTemplateService portalTemplateService,
            com.wificaptive.network.service.MacBlacklistService macBlacklistService) {
        this(locationRepository, sessionRepository, deviceService, gatewayAdapter, auditService,
                campaignService, surveyService, otpVerificationService, portalTemplateService,
                macBlacklistService, null);
    }

    @jakarta.annotation.PostConstruct
    public void init() {
        refreshInfraMacCacheIfNeeded();
    }

    @jakarta.annotation.PreDestroy
    public void shutdown() {
        gatewayAsyncExecutor.shutdown();
    }

    private void refreshInfraMacCacheIfNeeded() {
        if (networkDeviceRepository == null) return;
        Instant now = Instant.now();
        if (java.time.Duration.between(lastInfraMacRefresh, now).toMinutes() >= INFRA_MAC_CACHE_TTL_MINUTES || infraMacCache.isEmpty()) {
            synchronized (infraMacCache) {
                if (java.time.Duration.between(lastInfraMacRefresh, now).toMinutes() >= INFRA_MAC_CACHE_TTL_MINUTES || infraMacCache.isEmpty()) {
                    try {
                        List<String> macs = networkDeviceRepository.findMacAddressesByDeviceTypeIn(List.of("ROUTER", "GATEWAY", "SWITCH"));
                        infraMacCache.clear();
                        if (macs != null) {
                            for (String m : macs) {
                                if (m != null) {
                                    infraMacCache.add(m.replaceAll("[^a-fA-F0-9]", "").toLowerCase());
                                }
                            }
                        }
                        lastInfraMacRefresh = now;
                        log.info("[PortalService] Refreshed infra MAC cache: {} devices cached in RAM", infraMacCache.size());
                    } catch (Exception e) {
                        log.warn("Failed to refresh infra MAC cache: {}", e.getMessage());
                    }
                }
            }
        }
    }

    public void invalidateInfraMacCache() {
        infraMacCache.clear();
        lastInfraMacRefresh = Instant.EPOCH;
    }

    public void invalidatePortalCache() {
        portalDataCache.clear();
        primaryRouterCache.clear();
        locationBySlugCache.clear();
        if (portalLoadLocks.size() > 8000) {
            portalLoadLocks.clear();
        }
        log.info("[PortalService] Invalidated portal metadata and router cache");
    }

    @Transactional(readOnly = true)
    public PortalInitResponse getPortalInit(String locationSlug, HttpServletRequest request) {
        return getPortalInit(locationSlug, null, request);
    }

    @Transactional(readOnly = true)
    public PortalInitResponse getPortalInit(String locationSlug, String apMac, HttpServletRequest request) {
        String cacheKey = (locationSlug != null && !locationSlug.isBlank())
                ? locationSlug.trim().toLowerCase()
                : (StringUtils.hasText(apMac) ? "ap_" + normalizeMacAddress(apMac) : "default");

        CachedLocationPortalData cached = portalDataCache.get(cacheKey);
        if (cached == null || cached.isExpired()) {
            cached = loadAndCachePortalData(locationSlug, apMac, cacheKey);
        }

        String clientIp = resolveClientIp(request);
        String clientMacHint = resolveClientMac(request, null);

        boolean isMock = gatewayAdapter.getStatus().isSimulated();
        String notice = isMock
                ? "Simulated Gateway Mode: Network authorization is simulated for MVP testing. Physical firewall access has not been modified."
                : "Live Gateway Connected.";

        PortalInitResponse response = new PortalInitResponse(
                cached.locationDto,
                clientIp,
                clientMacHint,
                isMock,
                notice
        );

        response.setActiveCampaign(cached.activeCampaign);
        response.setActiveSurvey(cached.activeSurvey);
        response.setPortalTemplate(cached.portalTemplate);

        // Check if MAC is remembered (can bypass OTP)
        boolean isRemembered = otpVerificationService != null && otpVerificationService.isMacRemembered(clientMacHint);
        response.setMacRemembered(isRemembered);
        response.setOtpRequired(!isRemembered);

        return response;
    }

    private CachedLocationPortalData loadAndCachePortalData(String locationSlug, String apMac, String cacheKey) {
        CachedLocationPortalData existing = portalDataCache.get(cacheKey);
        if (existing != null && !existing.isExpired()) {
            return existing;
        }

        Object loadLock = portalLoadLocks.computeIfAbsent(cacheKey, k -> new Object());
        synchronized (loadLock) {
            existing = portalDataCache.get(cacheKey);
            if (existing != null && !existing.isExpired()) {
                return existing;
            }

            WifiLocation location = null;
            if (StringUtils.hasText(locationSlug)) {
                location = locationRepository.findBySlug(locationSlug.trim())
                        .orElse(null);
            }

            // Auto-resolve location by AP / Gateway MAC address if locationSlug was not provided or not matched
            if (location == null && StringUtils.hasText(apMac) && networkDeviceRepository != null) {
                String cleanMac = normalizeMacAddress(apMac);
                var deviceOpt = networkDeviceRepository.findByMacAddress(cleanMac);
                if (deviceOpt.isPresent() && deviceOpt.get().getLocation() != null && deviceOpt.get().getLocation().isActive()) {
                    location = deviceOpt.get().getLocation();
                    log.info("[Portal] Auto-resolved location '{}' from AP MAC '{}'", location.getName(), cleanMac);
                }
            }

            if (location == null) {
                location = locationRepository.findBySlug("hp-hb-nvh01")
                        .orElseGet(() -> {
                            List<WifiLocation> activeLocations = locationRepository.findByActiveTrue();
                            return activeLocations.isEmpty() ? null : activeLocations.get(0);
                        });
            }

            if (location == null || !location.isActive()) {
                throw new ResourceNotFoundException("Active Wi-Fi location not found for captive portal initialization");
            }

            LocationDto locDto = LocationDto.from(location);

            com.wificaptive.campaigns.dto.CampaignDto campaignDto = null;
            com.wificaptive.surveys.dto.SurveyDto surveyDto = null;

            if (campaignService != null) {
                com.wificaptive.campaigns.entity.Campaign activeCampaign = campaignService.getActiveCampaignForLocation(
                        location.getId(),
                        location.getAdminUnitId()
                );
                if (activeCampaign != null) {
                    campaignDto = com.wificaptive.campaigns.dto.CampaignDto.from(activeCampaign);
                    if (surveyService != null) {
                        surveyDto = surveyService.getActiveSurveyForCampaign(activeCampaign.getId());
                    }
                }
            }

            if (surveyDto == null && surveyService != null) {
                surveyDto = surveyService.getLatestActiveSurvey();
            }

            com.wificaptive.portal.template.dto.PortalTemplateDto templateDto = null;
            if (portalTemplateService != null) {
                templateDto = portalTemplateService.getDefaultOrActive();
            }

            CachedLocationPortalData data = new CachedLocationPortalData(
                    locDto,
                    campaignDto,
                    surveyDto,
                    templateDto,
                    Instant.now().plus(PORTAL_CACHE_TTL_MINUTES, ChronoUnit.MINUTES)
            );

            portalDataCache.put(cacheKey, data);
            if (location.getSlug() != null) {
                portalDataCache.put(location.getSlug().trim().toLowerCase(), data);
            }
            return data;
        }
    }

    public GuestLoginResponse authenticateGuest(GuestLoginRequest request, HttpServletRequest httpRequest) {
        if (!request.isConsentGiven()) {
            throw new BadRequestException("You must accept the Terms and Conditions to access the network.");
        }

        String trimmedSlug = request.getLocationSlug().trim();
        String slugKey = trimmedSlug.toLowerCase();
        Instant lookupNow = Instant.now();
        CachedLocationEntity cachedLoc = locationBySlugCache.get(slugKey);
        WifiLocation location;
        if (cachedLoc != null && cachedLoc.expiresAt().isAfter(lookupNow)) {
            location = cachedLoc.location();
        } else {
            location = locationRepository.findBySlug(trimmedSlug)
                    .orElseThrow(() -> new ResourceNotFoundException("WifiLocation", "slug", request.getLocationSlug()));
            if (location.isActive()) {
                if (locationBySlugCache.size() > 5000) {
                    locationBySlugCache.clear();
                }
                locationBySlugCache.put(slugKey, new CachedLocationEntity(location, lookupNow.plusSeconds(LOCATION_SLUG_CACHE_TTL_SECONDS)));
            }
        }

        if (!location.isActive()) {
            throw new BadRequestException("This Wi-Fi location is currently inactive.");
        }

        String clientIp = resolveClientIp(httpRequest);
        String macAddress = resolveClientMac(httpRequest, request.getMacAddress());
        String userAgent = httpRequest != null ? httpRequest.getHeader("User-Agent") : "Unknown";

        // Track and inspect device
        Device device = deviceService.registerOrUpdateDevice(macAddress, clientIp, userAgent);
        if (device.isBlocked()) {
            throw new BadRequestException("This device (MAC: " + macAddress + ") has been blocked by network administration.");
        }

        // Check MAC Blacklist
        if (macBlacklistService != null && macBlacklistService.isBlacklisted(macAddress)) {
            throw new BadRequestException("Thiết bị có địa chỉ MAC " + macAddress + " nằm trong danh sách cấm truy cập (Blacklist) của cơ quan an ninh mạng.");
        }

        Instant now = Instant.now();

        // Close any prior active sessions for this device first (renewal / re-authentication)
        var liveGwnAdapter = resolveLiveGwnAdapter();
        boolean useAsyncGwn = asyncBypassOnLogin && liveGwnAdapter != null;
        CachedRouterInfo loginRouterInfo = useAsyncGwn && bypassOnLogin
                ? resolvePrimaryRouterInfo(location)
                : null;

        List<GuestSession> existingActive = sessionRepository.findActiveSessionsByMac(macAddress, now);
        if (!existingActive.isEmpty()) {
            for (GuestSession prior : existingActive) {
                log.info("Closing previous session {} for MAC {} due to re-authentication", prior.getId(), macAddress);
                if (useAsyncGwn) {
                    if (bypassOnLogin) {
                        CachedRouterInfo priorRouter = resolvePrimaryRouterInfo(prior.getLocation());
                        if (!sameGwnBypassScope(priorRouter, loginRouterInfo)) {
                            UUID pId = prior.getId();
                            String pRef = prior.getGatewayReference();
                            gatewayAsyncExecutor.submit(() -> {
                                try {
                                    liveGwnAdapter.revokeSessionForRouter(
                                            pId, macAddress, clientIp, pRef,
                                            priorRouter != null ? priorRouter.routerMac() : null,
                                            priorRouter != null ? priorRouter.gwnNetworkId() : null);
                                } catch (Exception e) {
                                    log.debug("[Async GWN] Revoke prior session {} error: {}", pId, e.getMessage());
                                }
                            });
                        } else {
                            // A re-login replaces the session for this MAC. Revoking the same
                            // router/network asynchronously can race with the new authorization
                            // and leave the device blocked after a successful login.
                            log.debug("[Async GWN] Keeping bypass for MAC {} during re-authentication on the same router/network", macAddress);
                        }
                    }
                } else {
                    revokeGatewayForLocation(prior.getId(), macAddress, clientIp, prior.getGatewayReference(), prior.getLocation());
                }
                prior.setStatus(SessionStatus.EXPIRED);
                prior.setRevokedAt(now);
                prior.setRevokeReason("Đăng nhập phiên mới thay thế");
            }
            sessionRepository.saveAll(existingActive);
        }

        // Fast non-blocking path for Production GWN + RADIUS: commit session once, warm Redis, release Tomcat thread immediately
        if (useAsyncGwn) {
            String sessionToken = "sess_" + UUID.randomUUID().toString().replace("-", "");
            String gatewayRef = "GWN-RAD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            int durationMin = location.getSessionDurationMinutes() != null ? location.getSessionDurationMinutes() : 120;

            GuestSession session = new GuestSession();
            session.setSessionToken(sessionToken);
            session.setLocation(location);
            session.setDevice(device);
            session.setMacAddress(macAddress);
            session.setIpAddress(clientIp);
            session.setGuestName(StringUtils.hasText(request.getGuestName()) ? request.getGuestName().trim() : "Guest User");
            session.setGuestContact(StringUtils.hasText(request.getGuestContact()) ? request.getGuestContact().trim() : null);
            session.setConsentGiven(true);
            session.setConsentTimestamp(now);
            session.setStatus(SessionStatus.AUTHORIZED);
            session.setAuthorizedAt(now);
            session.setExpiresAt(now.plus(durationMin, ChronoUnit.MINUTES));
            session.setGatewayReference(gatewayRef);

            GuestSession savedSession = sessionRepository.save(session);

            if (embeddedRadiusServer != null) {
                embeddedRadiusServer.cacheAuthorizedSession(macAddress, savedSession.getExpiresAt());
            }

            if (bypassOnLogin) {
                UUID sId = savedSession.getId();
                gatewayAsyncExecutor.submit(() -> {
                    try {
                        liveGwnAdapter.authorizeSessionForRouter(
                                sId, macAddress, clientIp, durationMin,
                                loginRouterInfo != null ? loginRouterInfo.routerMac() : null,
                                loginRouterInfo != null ? loginRouterInfo.gwnNetworkId() : null);
                    } catch (Exception e) {
                        log.warn("[Async GWN] Background bypass failed for session {}: {}", sId, e.getMessage());
                    }
                });
            }

            auditService.recordEvent(
                    AuditAction.SESSION_CREATE,
                    "guest:" + macAddress,
                    clientIp,
                    "SESSION",
                    savedSession.getId().toString(),
                    bypassOnLogin ? "Guest session authorized (RADIUS + Async GWN)" : "Guest session authorized (RADIUS)"
            );

            GuestLoginResponse response = new GuestLoginResponse();
            response.setSessionId(savedSession.getId());
            response.setSessionToken(savedSession.getSessionToken());
            response.setLocationName(location.getName());
            response.setDurationMinutes(durationMin);
            response.setStatus(SessionStatus.AUTHORIZED);
            response.setSimulated(false);
            response.setSimulatedNotice("Network access authorized via RADIUS + async gateway.");
            response.setExpiresAt(savedSession.getExpiresAt());
            response.setMessage("Internet access granted. Welcome to " + location.getName() + "!");
            return response;
        }

        // 1. Prepare session in memory
        String sessionToken = "sess_" + UUID.randomUUID().toString().replace("-", "");

        GuestSession session = new GuestSession();
        session.setSessionToken(sessionToken);
        session.setLocation(location);
        session.setDevice(device);
        session.setMacAddress(macAddress);
        session.setIpAddress(clientIp);
        session.setGuestName(StringUtils.hasText(request.getGuestName()) ? request.getGuestName().trim() : "Guest User");
        session.setGuestContact(StringUtils.hasText(request.getGuestContact()) ? request.getGuestContact().trim() : null);
        session.setConsentGiven(true);
        session.setConsentTimestamp(now);
        session.setStatus(SessionStatus.PENDING);

        GuestSession savedSession = sessionRepository.save(session);

        // 2. Invoke Gateway Adapter for network authorization (resolve Router GWN dynamically by location)
        log.info("Requesting gateway authorization for session {} (MAC: {}, IP: {}, Duration: {}m, Location: {})...",
                savedSession.getId(), macAddress, clientIp, location.getSessionDurationMinutes(), location.getSlug());

        GatewayAuthResult authResult = authorizeGatewayForLocation(
                savedSession.getId(),
                macAddress,
                clientIp,
                location.getSessionDurationMinutes(),
                location
        );

        GuestLoginResponse response = new GuestLoginResponse();
        response.setSessionId(savedSession.getId());
        response.setSessionToken(savedSession.getSessionToken());
        response.setLocationName(location.getName());
        response.setDurationMinutes(location.getSessionDurationMinutes());

        if (authResult.isSuccess()) {
            savedSession.setStatus(SessionStatus.AUTHORIZED);
            savedSession.setAuthorizedAt(now);
            savedSession.setExpiresAt(now.plus(location.getSessionDurationMinutes(), ChronoUnit.MINUTES));
            savedSession.setGatewayReference(authResult.getGatewayReference());
            sessionRepository.save(savedSession);

            if (embeddedRadiusServer != null) {
                embeddedRadiusServer.cacheAuthorizedSession(macAddress, savedSession.getExpiresAt());
            }

            response.setStatus(SessionStatus.AUTHORIZED);
            response.setSimulated(authResult.isSimulated());
            response.setSimulatedNotice(authResult.isSimulated()
                    ? "Authorization simulated in Mock Mode. Real Internet connectivity requires physical gateway enforcement (OPNsense)."
                    : "Network access authorized by gateway.");
            response.setExpiresAt(savedSession.getExpiresAt());
            response.setMessage("Internet access granted. Welcome to " + location.getName() + "!");

            // ĐỀ XUẤT 2: Ghi Audit Log bất đồng bộ qua In-Memory Queue (không chiếm giữ kết nối DB)
            auditService.recordEvent(
                    AuditAction.SESSION_CREATE,
                    "guest:" + macAddress,
                    clientIp,
                    "SESSION",
                    savedSession.getId().toString(),
                    "Guest session authorized via " + (authResult.isSimulated() ? "Mock Gateway" : "Live Gateway")
            );

            return response;
        } else {
            savedSession.setStatus(SessionStatus.FAILED);
            savedSession.setFailureReason(authResult.getMessage());
            sessionRepository.save(savedSession);

            response.setStatus(SessionStatus.FAILED);
            response.setSimulated(authResult.isSimulated());
            response.setSimulatedNotice(authResult.getMessage());
            response.setMessage("Gateway authorization failed: " + authResult.getMessage());

            throw new GatewayException("Gateway rejected session authorization: " + authResult.getMessage(), authResult.getStatusCode());
        }
    }

    @Transactional
    public GuestSessionStatusResponse getGuestSessionStatus(String token) {
        GuestSession session = sessionRepository.findBySessionToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("GuestSession", "token", token));

        Instant now = Instant.now();
        // Check dynamic expiration
        if (session.getStatus() == SessionStatus.AUTHORIZED && session.getExpiresAt() != null && session.getExpiresAt().isBefore(now)) {
            log.info("Session {} token {} reached TTL, marking as EXPIRED", session.getId(), token);
            revokeGatewayAsyncOrSync(session);
            session.setStatus(SessionStatus.EXPIRED);
            session.setRevokedAt(now);
            session.setRevokeReason("Hết thời gian sử dụng (TTL)");
            sessionRepository.save(session);
        }

        GuestSessionStatusResponse resp = new GuestSessionStatusResponse();
        resp.setSessionToken(session.getSessionToken());
        resp.setStatus(session.getStatus());
        resp.setSimulated(gatewayAdapter.getStatus().isSimulated());
        resp.setSimulatedNotice(resp.isSimulated()
                ? "Simulated Gateway: Network session tracked in database. Physical router enforcement not engaged."
                : "Active hardware gateway enforcement.");

        if (session.getStatus() == SessionStatus.AUTHORIZED && session.getExpiresAt() != null) {
            long remaining = (session.getExpiresAt().toEpochMilli() - now.toEpochMilli()) / 1000;
            resp.setRemainingSeconds(Math.max(0, remaining));
        } else {
            resp.setRemainingSeconds(0L);
        }

        resp.setExpiresAt(session.getExpiresAt());
        resp.setAuthorizedAt(session.getAuthorizedAt());
        resp.setLocationName(session.getLocation() != null ? session.getLocation().getName() : "Public Wi-Fi");
        resp.setMacAddress(session.getMacAddress());
        resp.setIpAddress(session.getIpAddress());
        resp.setRevokeReason(session.getRevokeReason());

        if (campaignService != null && session.getLocation() != null) {
            com.wificaptive.campaigns.entity.Campaign activeCampaign = campaignService.getActiveCampaignForLocation(
                    session.getLocation().getId(),
                    session.getLocation().getAdminUnitId()
            );
            if (activeCampaign != null) {
                resp.setActiveCampaign(com.wificaptive.campaigns.dto.CampaignDto.from(activeCampaign));
            }
        }

        return resp;
    }

    @Transactional
    public GuestSessionStatusResponse disconnectGuestSession(String token) {
        GuestSession session = sessionRepository.findBySessionToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("GuestSession", "token", token));

        if (session.getStatus() == SessionStatus.AUTHORIZED) {
            revokeGatewayAsyncOrSync(session);
            session.setStatus(SessionStatus.REVOKED);
            session.setRevokedAt(Instant.now());
            session.setRevokedBy("guest");
            session.setRevokeReason("Voluntary guest disconnect from session status page");
            sessionRepository.save(session);

            if (embeddedRadiusServer != null) {
                embeddedRadiusServer.evictCachedSession(session.getMacAddress());
            }
            auditService.recordEvent(
                    AuditAction.SESSION_REVOKE,
                    "guest:" + session.getMacAddress(),
                    session.getIpAddress(),
                    "SESSION",
                    session.getId().toString(),
                    "Guest disconnected session from status page"
            );
        }

        return getGuestSessionStatus(token);
    }

    private void revokeGatewayAsyncOrSync(GuestSession session) {
        com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter liveGwnAdapter = unwrapGwnAdapter();
        if (asyncBypassOnLogin && liveGwnAdapter != null && liveGwnAdapter.isLiveCredentialsConfigured()) {
            CachedRouterInfo routerInfo = resolvePrimaryRouterInfo(session.getLocation());
            UUID sId = session.getId();
            String mac = session.getMacAddress();
            String ip = session.getIpAddress();
            String gwRef = session.getGatewayReference();
            gatewayAsyncExecutor.submit(() -> {
                try {
                    liveGwnAdapter.revokeSessionForRouter(
                            sId, mac, ip, gwRef,
                            routerInfo != null ? routerInfo.routerMac() : null,
                            routerInfo != null ? routerInfo.gwnNetworkId() : null);
                } catch (Exception e) {
                    log.warn("[Async GWN] Background revoke failed for session {}: {}", sId, e.getMessage());
                }
            });
            return;
        }
        gatewayAdapter.revokeSession(session.getId(), session.getMacAddress(), session.getIpAddress(), session.getGatewayReference());
    }

    private com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter unwrapGwnAdapter() {
        if (gatewayAdapter instanceof com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter gwnAdapter) {
            return gwnAdapter;
        }
        if (gatewayAdapter instanceof com.wificaptive.gateway.adapter.DelegatingGatewayAdapter delegating
                && delegating.getActiveDelegate() instanceof com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter gwnAdapter) {
            return gwnAdapter;
        }
        return null;
    }

    private com.wificaptive.gateway.adapter.GwnCloudGatewayAdapter resolveLiveGwnAdapter() {
        var gwn = unwrapGwnAdapter();
        return (gwn != null && gwn.isLiveCredentialsConfigured()) ? gwn : null;
    }

    private GatewayAuthResult authorizeGatewayForLocation(
            UUID sessionId,
            String clientMac,
            String clientIp,
            Integer durationMinutes,
            WifiLocation location
    ) {
        var gwnAdapter = unwrapGwnAdapter();
        if (gwnAdapter != null) {
            CachedRouterInfo router = resolvePrimaryRouterInfo(location);
            String routerMac = router != null ? router.routerMac() : null;
            String netId = router != null ? router.gwnNetworkId() : null;
            return gwnAdapter.authorizeSessionForRouter(
                    sessionId, clientMac, clientIp, durationMinutes, routerMac, netId);
        }
        return gatewayAdapter.authorizeSession(sessionId, clientMac, clientIp, durationMinutes);
    }

    private void revokeGatewayForLocation(
            UUID sessionId,
            String clientMac,
            String clientIp,
            String gatewayReference,
            WifiLocation location
    ) {
        var gwnAdapter = unwrapGwnAdapter();
        if (gwnAdapter != null) {
            CachedRouterInfo router = resolvePrimaryRouterInfo(location);
            String routerMac = router != null ? router.routerMac() : null;
            String netId = router != null ? router.gwnNetworkId() : null;
            gwnAdapter.revokeSessionForRouter(sessionId, clientMac, clientIp, gatewayReference, routerMac, netId);
            return;
        }
        gatewayAdapter.revokeSession(sessionId, clientMac, clientIp, gatewayReference);
    }

    private CachedRouterInfo resolvePrimaryRouterInfo(WifiLocation location) {
        if (location == null || location.getId() == null || networkDeviceRepository == null) {
            return null;
        }
        CachedRouterInfo cached = primaryRouterCache.get(location.getId());
        if (cached != null && !cached.isExpired()) {
            return cached;
        }
        com.wificaptive.devices.entity.NetworkDevice router = resolvePrimaryRouter(location);
        CachedRouterInfo info = new CachedRouterInfo(
                router != null ? router.getMacAddress() : null,
                router != null ? router.getGwnNetworkId() : null,
                Instant.now().plusSeconds(300)
        );
        primaryRouterCache.put(location.getId(), info);
        return info;
    }

    private boolean sameGwnBypassScope(CachedRouterInfo left, CachedRouterInfo right) {
        if (left == null || right == null) {
            return left == right;
        }
        boolean sameRouter = left.routerMac() == null
                ? right.routerMac() == null
                : left.routerMac().equalsIgnoreCase(right.routerMac());
        return sameRouter && java.util.Objects.equals(left.gwnNetworkId(), right.gwnNetworkId());
    }

    private com.wificaptive.devices.entity.NetworkDevice resolvePrimaryRouter(WifiLocation location) {
        if (location == null || location.getId() == null || networkDeviceRepository == null) {
            return null;
        }
        try {
            List<com.wificaptive.devices.entity.NetworkDevice> routers =
                    networkDeviceRepository.findByLocationIdAndDeviceType(location.getId(), "ROUTER");
            if (routers == null || routers.isEmpty()) {
                return null;
            }
            return routers.stream()
                    .filter(r -> "ONLINE".equalsIgnoreCase(r.getStatus()))
                    .findFirst()
                    .orElse(routers.get(0));
        } catch (Exception e) {
            log.debug("Could not resolve primary router for location {}: {}", location.getId(), e.getMessage());
            return null;
        }
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) return "127.0.0.1";
        // Check query param from GWN redirection first if present (Grandstream passes ?client_ip=...)
        String queryIp = request.getParameter("client_ip");
        if (!StringUtils.hasText(queryIp)) queryIp = request.getParameter("ip");
        if (StringUtils.hasText(queryIp)) {
            return queryIp.trim();
        }

        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return (ip != null && !ip.isBlank()) ? ip : "127.0.0.1";
    }

    private boolean isInfrastructureDeviceMac(String mac) {
        if (!StringUtils.hasText(mac) || networkDeviceRepository == null) return false;
        String clean = mac.replaceAll("[^a-fA-F0-9]", "").toLowerCase();
        if (clean.length() == 12) {
            char secondHex = clean.charAt(1);
            // IEEE 802 U/L bit check: Private / Randomized MAC addresses (iOS, Android, Windows) have bit 1 set (2, 6, a, e)
            if (secondHex == '2' || secondHex == '6' || secondHex == 'a' || secondHex == 'e') {
                return false;
            }
        }
        refreshInfraMacCacheIfNeeded();
        return infraMacCache.contains(clean);
    }

    private String resolveClientMac(HttpServletRequest request, String requestedMac) {
        if (StringUtils.hasText(requestedMac) && MAC_PATTERN.matcher(requestedMac.trim()).matches()) {
            String candidate = requestedMac.trim().toLowerCase();
            if (!isInfrastructureDeviceMac(candidate)) {
                return candidate;
            }
            log.warn("Candidate requestedMac {} belongs to an infrastructure AP/Router, ignoring as client MAC", candidate);
        }

        if (request != null) {
            String queryMac = request.getParameter("client_mac");
            if (!StringUtils.hasText(queryMac)) queryMac = request.getParameter("clientMac");
            if (!StringUtils.hasText(queryMac)) queryMac = request.getParameter("usermac");
            if (!StringUtils.hasText(queryMac)) queryMac = request.getParameter("u_mac");

            // Look for AP MAC in query params
            String apMac = request.getParameter("ap_mac");
            if (!StringUtils.hasText(apMac)) apMac = request.getParameter("apmac");
            if (!StringUtils.hasText(apMac)) apMac = request.getParameter("gw_mac");

            // Only check fallback "mac" query parameter if it doesn't match the AP MAC
            if (!StringUtils.hasText(queryMac)) {
                String generalMac = request.getParameter("mac");
                if (StringUtils.hasText(generalMac) && (apMac == null || !generalMac.equalsIgnoreCase(apMac))) {
                    queryMac = generalMac;
                }
            }

            if (StringUtils.hasText(queryMac)) {
                String normalized = normalizeMacAddress(queryMac).toLowerCase();
                if (MAC_PATTERN.matcher(normalized).matches() && !isInfrastructureDeviceMac(normalized)) {
                    return normalized;
                }
            }

            String headerMac = request.getHeader("X-Client-MAC");
            if (StringUtils.hasText(headerMac)) {
                String normalized = normalizeMacAddress(headerMac).toLowerCase();
                if (MAC_PATTERN.matcher(normalized).matches() && !isInfrastructureDeviceMac(normalized)) {
                    return normalized;
                }
            }
        }

        // Deterministic fallback for local browser testing
        String ip = resolveClientIp(request);
        int hash = Math.abs(ip.hashCode() % 0xFF);
        return String.format("02:42:ac:11:00:%02x", hash);
    }

    private String normalizeMacAddress(String mac) {
        if (mac == null) return "";
        String clean = mac.replaceAll("[^a-fA-F0-9]", "").toUpperCase();
        if (clean.length() == 12) {
            return String.format("%s:%s:%s:%s:%s:%s",
                    clean.substring(0, 2), clean.substring(2, 4), clean.substring(4, 6),
                    clean.substring(6, 8), clean.substring(8, 10), clean.substring(10, 12));
        }
        return mac.trim().toUpperCase();
    }
}
