package com.wificaptive.network.service;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wificaptive.network.config.OpensearchProperties;
import com.wificaptive.network.dto.AccessLogRetentionDto;
import com.wificaptive.network.dto.OpenSearchStatusDto;
import com.wificaptive.network.dto.OpenSearchSyncResultDto;
import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.repository.AccessLogRetentionRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class OpenSearchLogService {

    private static final Logger log = LoggerFactory.getLogger(OpenSearchLogService.class);
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter INDEX_MONTH_FMT = DateTimeFormatter.ofPattern("yyyy.MM");
    private static final int QUEUE_BATCH_SIZE = 500;

    private final OpensearchProperties properties;
    private final AccessLogRetentionRepository retentionRepository;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final BlockingQueue<AccessLogRetention> indexQueue = new LinkedBlockingQueue<>(20000);
    private final AtomicBoolean templateInitialized = new AtomicBoolean(false);

    public OpenSearchLogService(
            OpensearchProperties properties,
            AccessLogRetentionRepository retentionRepository,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.retentionRepository = retentionRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.httpClient = buildHttpClient(properties);
    }

    private HttpClient buildHttpClient(OpensearchProperties props) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, props.getConnectTimeoutMs())));
        if (props.isInsecureSsl()) {
            try {
                TrustManager[] trustAll = new TrustManager[]{
                        new X509TrustManager() {
                            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                            public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                            public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                        }
                };
                SSLContext sc = SSLContext.getInstance("TLS");
                sc.init(null, trustAll, new SecureRandom());
                builder.sslContext(sc);
            } catch (Exception e) {
                log.warn("[OpenSearch] Could not initialize custom SSLContext: {}", e.getMessage());
            }
        }
        return builder.build();
    }

    public boolean isEnabled() {
        return properties.isEnabled() && !resolveEndpoints().isEmpty();
    }

    /**
     * Đẩy bản ghi vào hàng đợi bất đồng bộ để không làm chậm luồng ngắt phiên/xác thực Wi-Fi.
     */
    public void enqueue(AccessLogRetention record) {
        if (!isEnabled() || record == null) return;
        if (!indexQueue.offer(record)) {
            log.warn("[OpenSearch] Index queue full (20,000 items), dropping async enqueue for log id={}", record.getId());
        }
    }

    @Scheduled(fixedDelay = 2000)
    public void flushIndexQueue() {
        if (!isEnabled() || indexQueue.isEmpty()) return;
        List<AccessLogRetention> batch = new ArrayList<>(QUEUE_BATCH_SIZE);
        indexQueue.drainTo(batch, QUEUE_BATCH_SIZE);
        if (!batch.isEmpty()) {
            try {
                bulkIndexBatch(batch);
            } catch (Exception e) {
                log.warn("[OpenSearch] Async bulk index failed ({} docs): {}", batch.size(), e.getMessage());
            }
        }
    }

    @PreDestroy
    public void onShutdown() {
        if (!isEnabled() || indexQueue.isEmpty()) return;
        List<AccessLogRetention> remaining = new ArrayList<>();
        indexQueue.drainTo(remaining);
        if (!remaining.isEmpty()) {
            try {
                bulkIndexBatch(remaining);
            } catch (Exception e) {
                log.warn("[OpenSearch] Flush remaining {} docs on shutdown failed: {}", remaining.size(), e.getMessage());
            }
        }
    }

    public int bulkIndexBatch(List<AccessLogRetention> records) {
        if (!isEnabled() || records == null || records.isEmpty()) return 0;
        ensureIndexTemplateBestEffort();

        StringBuilder ndjson = new StringBuilder(records.size() * 320);
        for (AccessLogRetention r : records) {
            if (r == null) continue;
            Instant ts = r.getAuthenticatedAt() != null ? r.getAuthenticatedAt() : Instant.now();
            String indexName = buildMonthlyIndexName(ts);
            String docId = r.getId() != null
                    ? "access-log-" + r.getId()
                    : "access-log-tok-" + UUID.nameUUIDFromBytes(
                            (String.valueOf(r.getSessionToken()) + "|" + r.getClientMac() + "|" + ts).getBytes(StandardCharsets.UTF_8));

            Map<String, Object> actionMeta = Map.of("index", Map.of("_index", indexName, "_id", docId));
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("id", r.getId());
            doc.put("sessionId", r.getSessionId());
            doc.put("sessionToken", r.getSessionToken());
            doc.put("clientMac", r.getClientMac());
            doc.put("clientMacLower", r.getClientMac() != null ? r.getClientMac().toLowerCase(Locale.ROOT) : "");
            doc.put("clientIp", r.getClientIp());
            doc.put("locationId", r.getLocationId());
            doc.put("locationName", r.getLocationName());
            doc.put("phoneNumber", r.getPhoneNumber());
            doc.put("authenticatedAt", ts.toString());
            doc.put("@timestamp", ts.toString());
            doc.put("disconnectedAt", r.getDisconnectedAt() != null ? r.getDisconnectedAt().toString() : null);
            doc.put("durationSeconds", r.getDurationSeconds() != null ? r.getDurationSeconds() : 0L);
            doc.put("bytesIn", r.getBytesIn() != null ? r.getBytesIn() : 0L);
            doc.put("bytesOut", r.getBytesOut() != null ? r.getBytesOut() : 0L);
            doc.put("terminationReason", r.getTerminationReason());
            doc.put("retainedUntil", r.getRetainedUntil() != null ? r.getRetainedUntil().toString() : null);
            doc.put("createdAt", r.getCreatedAt() != null ? r.getCreatedAt().toString() : ts.toString());

            try {
                ndjson.append(objectMapper.writeValueAsString(actionMeta)).append('\n');
                ndjson.append(objectMapper.writeValueAsString(doc)).append('\n');
            } catch (Exception e) {
                log.warn("[OpenSearch] Failed serializing doc id={}: {}", r.getId(), e.getMessage());
            }
        }

        if (ndjson.isEmpty()) return 0;

        HttpResponse<String> resp = sendRequest("POST", "/_bulk", ndjson.toString(), "application/x-ndjson");
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("OpenSearch _bulk HTTP " + resp.statusCode() + ": " + truncate(resp.body(), 240));
        }

        try {
            JsonNode root = objectMapper.readTree(resp.body());
            boolean hasErrors = root.path("errors").asBoolean(false);
            if (hasErrors) {
                log.warn("[OpenSearch] Bulk response reported partial item errors: {}", truncate(resp.body(), 300));
            }
            return records.size();
        } catch (Exception e) {
            return records.size();
        }
    }

    public Page<AccessLogRetentionDto> searchLogs(
            String clientMac,
            UUID locationId,
            Instant startDate,
            Instant endDate,
            Pageable pageable
    ) {
        if (!isEnabled()) {
            throw new IllegalStateException("OpenSearch đang tắt (OPENSEARCH_ENABLED=false).");
        }

        List<Map<String, Object>> filters = new ArrayList<>();
        if (clientMac != null && !clientMac.isBlank()) {
            String cleanLower = clientMac.trim().toLowerCase(Locale.ROOT);
            filters.add(Map.of("wildcard", Map.of("clientMacLower", Map.of("value", "*" + cleanLower + "*"))));
        }
        if (locationId != null) {
            filters.add(Map.of("term", Map.of("locationId", locationId.toString())));
        }

        Map<String, Object> rangeSpec = new LinkedHashMap<>();
        if (startDate != null) {
            rangeSpec.put("gte", startDate.toString());
        }
        if (endDate != null) {
            rangeSpec.put("lte", endDate.toString());
        }
        if (!rangeSpec.isEmpty()) {
            filters.add(Map.of("range", Map.of("authenticatedAt", rangeSpec)));
        }

        Map<String, Object> boolQuery = filters.isEmpty()
                ? Map.of("match_all", Map.of())
                : Map.of("bool", Map.of("filter", filters));

        int pageNum = Math.max(0, pageable.getPageNumber());
        int pageSize = Math.min(200, Math.max(1, pageable.getPageSize()));

        Map<String, Object> searchBody = new LinkedHashMap<>();
        searchBody.put("from", pageNum * pageSize);
        searchBody.put("size", pageSize);
        searchBody.put("track_total_hits", true);
        searchBody.put("query", boolQuery);
        searchBody.put("sort", List.of(Map.of("authenticatedAt", Map.of("order", "desc"))));

        try {
            String payload = objectMapper.writeValueAsString(searchBody);
            String path = "/" + properties.getIndexPrefix().trim() + "-*/_search?ignore_unavailable=true";
            HttpResponse<String> resp = sendRequest("POST", path, payload, "application/json");
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IllegalStateException("OpenSearch _search HTTP " + resp.statusCode() + ": " + truncate(resp.body(), 240));
            }

            JsonNode root = objectMapper.readTree(resp.body());
            JsonNode hitsNode = root.path("hits");
            long totalHits = hitsNode.path("total").path("value").asLong(0L);
            List<AccessLogRetentionDto> content = new ArrayList<>();
            for (JsonNode hit : hitsNode.path("hits")) {
                JsonNode src = hit.path("_source");
                content.add(mapDocToDto(src));
            }
            return new PageImpl<>(content, PageRequest.of(pageNum, pageSize), totalHits);
        } catch (Exception e) {
            throw new IllegalStateException("Lỗi truy vấn OpenSearch: " + e.getMessage(), e);
        }
    }

    public OpenSearchStatusDto getStatus() {
        List<String> uris = resolveEndpoints();
        String endpoint = uris.isEmpty() ? "" : uris.get(0);
        if (!isEnabled()) {
            return new OpenSearchStatusDto(
                    false, false, endpoint, properties.getIndexPrefix(),
                    "DISABLED", 0L, properties.getRetentionDays(),
                    "OpenSearch đang tắt (OPENSEARCH_ENABLED=false)"
            );
        }
        try {
            HttpResponse<String> healthResp = sendRequest("GET", "/_cluster/health", null, "application/json");
            if (healthResp.statusCode() < 200 || healthResp.statusCode() >= 300) {
                return new OpenSearchStatusDto(
                        true, false, endpoint, properties.getIndexPrefix(),
                        "ERROR", 0L, properties.getRetentionDays(),
                        "HTTP " + healthResp.statusCode() + " từ OpenSearch"
                );
            }
            JsonNode hRoot = objectMapper.readTree(healthResp.body());
            String clusterStatus = hRoot.path("status").asText("UNKNOWN").toUpperCase(Locale.ROOT);

            long count = 0L;
            try {
                String countPath = "/" + properties.getIndexPrefix().trim() + "-*/_count?ignore_unavailable=true";
                HttpResponse<String> countResp = sendRequest("GET", countPath, null, "application/json");
                if (countResp.statusCode() >= 200 && countResp.statusCode() < 300) {
                    count = objectMapper.readTree(countResp.body()).path("count").asLong(0L);
                }
            } catch (Exception ignored) {}

            return new OpenSearchStatusDto(
                    true, true, endpoint, properties.getIndexPrefix(),
                    clusterStatus, count, properties.getRetentionDays(),
                    "Kết nối OpenSearch thành công (" + clusterStatus + ")"
            );
        } catch (Exception e) {
            return new OpenSearchStatusDto(
                    true, false, endpoint, properties.getIndexPrefix(),
                    "UNREACHABLE", 0L, properties.getRetentionDays(),
                    "Không kết nối được tới OpenSearch: " + e.getMessage()
            );
        }
    }

    /**
     * Đồng bộ toàn bộ dữ liệu Nhật ký truy cập đang có trên PostgreSQL sang OpenSearch.
     */
    public OpenSearchSyncResultDto syncAllHotLogs(int batchSize) {
        if (!isEnabled()) {
            return new OpenSearchSyncResultDto(false, 0L, 0L, "OpenSearch đang tắt (OPENSEARCH_ENABLED=false).");
        }
        int effectiveBatch = Math.min(2000, Math.max(50, batchSize));
        Instant lastCreatedAt = Instant.EPOCH;
        long totalScanned = 0L;
        long totalIndexed = 0L;
        Instant farFuture = Instant.now().plus(36500, ChronoUnit.DAYS);

        while (true) {
            List<AccessLogRetention> chunk = retentionRepository.findArchiveChunk(farFuture, lastCreatedAt, PageRequest.of(0, effectiveBatch));
            if (chunk.isEmpty()) break;
            lastCreatedAt = chunk.get(chunk.size() - 1).getAuthenticatedAt();
            totalScanned += chunk.size();
            totalIndexed += bulkIndexBatch(chunk);
            if (chunk.size() < effectiveBatch) break;
        }
        String msg = String.format("Đã đồng bộ %d/%d bản ghi nhật ký",
                totalIndexed, totalScanned, properties.getIndexPrefix());
        return new OpenSearchSyncResultDto(true, totalScanned, totalIndexed, msg);
    }

    /**
     * Xóa các index theo tháng quá hạn retentionDays (mặc định 365 ngày).
     */
    public int purgeExpiredMonthlyIndices(Instant now) {
        if (!isEnabled()) return 0;
        String prefix = properties.getIndexPrefix().trim() + "-";
        try {
            HttpResponse<String> resp = sendRequest("GET", "/_cat/indices/" + prefix + "*?format=json&h=index", null, "application/json");
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return 0;
            }
            JsonNode arr = objectMapper.readTree(resp.body());
            if (!arr.isArray()) return 0;

            Instant cutoff = now.minus(Math.max(30, properties.getRetentionDays()), ChronoUnit.DAYS);
            int deleted = 0;
            for (JsonNode item : arr) {
                String idxName = item.path("index").asText("");
                if (!idxName.startsWith(prefix)) continue;
                String suffix = idxName.substring(prefix.length());
                try {
                    YearMonth ym = YearMonth.parse(suffix, INDEX_MONTH_FMT);
                    Instant endOfMonth = ym.plusMonths(1).atDay(1).atStartOfDay(VN_ZONE).toInstant();
                    if (endOfMonth.isBefore(cutoff)) {
                        HttpResponse<String> delResp = sendRequest("DELETE", "/" + idxName, null, "application/json");
                        if (delResp.statusCode() >= 200 && delResp.statusCode() < 300) {
                            log.info("[OpenSearch] Purged expired monthly index {} (ended {})", idxName, endOfMonth);
                            deleted++;
                        }
                    }
                } catch (Exception ignored) {
                    // Ignore non-monthly custom index suffix
                }
            }
            return deleted;
        } catch (Exception e) {
            log.warn("[OpenSearch] Failed checking/purging expired monthly indices: {}", e.getMessage());
            return 0;
        }
    }

    private void ensureIndexTemplateBestEffort() {
        if (!templateInitialized.compareAndSet(false, true)) return;
        try {
            String tplName = properties.getIndexPrefix().trim() + "-template";
            String tplBody = """
                    {
                      "index_patterns": ["%s-*"],
                      "template": {
                        "mappings": {
                          "properties": {
                            "id": { "type": "keyword" },
                            "sessionId": { "type": "keyword" },
                            "sessionToken": { "type": "keyword" },
                            "clientMac": { "type": "keyword" },
                            "clientMacLower": { "type": "keyword" },
                            "clientIp": { "type": "ip" },
                            "locationId": { "type": "keyword" },
                            "locationName": { "type": "text" },
                            "phoneNumber": { "type": "keyword" },
                            "authenticatedAt": { "type": "date" },
                            "@timestamp": { "type": "date" },
                            "disconnectedAt": { "type": "date" },
                            "durationSeconds": { "type": "long" },
                            "bytesIn": { "type": "long" },
                            "bytesOut": { "type": "long" },
                            "terminationReason": { "type": "keyword" },
                            "retainedUntil": { "type": "date" },
                            "createdAt": { "type": "date" }
                          }
                        }
                      }
                    }
                    """.formatted(properties.getIndexPrefix().trim());
            sendRequest("PUT", "/_index_template/" + tplName, tplBody, "application/json");
        } catch (Exception e) {
            log.debug("[OpenSearch] Best-effort index template setup skipped: {}", e.getMessage());
        }
    }

    private AccessLogRetentionDto mapDocToDto(JsonNode src) {
        return new AccessLogRetentionDto(
                parseUuidOrNull(src.path("id").asText(null)),
                parseUuidOrNull(src.path("sessionId").asText(null)),
                src.path("sessionToken").asText(null),
                src.path("clientMac").asText(""),
                src.path("clientIp").asText("0.0.0.0"),
                parseUuidOrNull(src.path("locationId").asText(null)),
                src.path("locationName").asText(null),
                src.path("phoneNumber").asText(null),
                parseInstant(src.path("authenticatedAt").asText(null)),
                parseInstant(src.path("disconnectedAt").asText(null)),
                src.path("durationSeconds").asLong(0L),
                src.path("bytesIn").asLong(0L),
                src.path("bytesOut").asLong(0L),
                src.path("terminationReason").asText("USER_LOGOUT"),
                parseInstant(src.path("retainedUntil").asText(null)),
                parseInstant(src.path("createdAt").asText(null))
        );
    }

    private UUID parseUuidOrNull(String text) {
        if (text == null || text.isBlank() || "null".equalsIgnoreCase(text)) return null;
        try {
            return UUID.fromString(text.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Instant parseInstant(String text) {
        if (text == null || text.isBlank() || "null".equalsIgnoreCase(text)) return null;
        try {
            return Instant.parse(text);
        } catch (Exception e) {
            return null;
        }
    }

    private String buildMonthlyIndexName(Instant ts) {
        String ym = ts.atZone(VN_ZONE).format(INDEX_MONTH_FMT);
        return properties.getIndexPrefix().trim() + "-" + ym;
    }

    private List<String> resolveEndpoints() {
        if (properties.getUris() == null || properties.getUris().isBlank()) return List.of();
        List<String> list = new ArrayList<>();
        for (String raw : properties.getUris().split(",")) {
            String trimmed = raw.trim().replaceAll("/+$", "");
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }
        return list;
    }

    private HttpResponse<String> sendRequest(String method, String path, String body, String contentType) {
        List<String> endpoints = resolveEndpoints();
        if (endpoints.isEmpty()) {
            throw new IllegalStateException("Chưa cấu hình OPENSEARCH_URIS");
        }
        Exception lastEx = null;
        for (String base : endpoints) {
            try {
                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(base + path))
                        .timeout(Duration.ofMillis(Math.max(1000, properties.getRequestTimeoutMs())))
                        .header("Accept", "application/json");

                if (contentType != null) {
                    reqBuilder.header("Content-Type", contentType);
                }
                if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
                    String creds = properties.getUsername() + ":" + (properties.getPassword() != null ? properties.getPassword() : "");
                    String encoded = Base64.getEncoder().encodeToString(creds.getBytes(StandardCharsets.UTF_8));
                    reqBuilder.header("Authorization", "Basic " + encoded);
                }

                HttpRequest.BodyPublisher publisher = body != null
                        ? HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)
                        : HttpRequest.BodyPublishers.noBody();
                reqBuilder.method(method, publisher);

                return httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (Exception e) {
                lastEx = e;
                log.warn("[OpenSearch] Endpoint {} error on {} {}: {}", base, method, path, e.getMessage());
            }
        }
        throw new IllegalStateException("Không thể kết nối OpenSearch: " + (lastEx != null ? lastEx.getMessage() : "unknown"), lastEx);
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
