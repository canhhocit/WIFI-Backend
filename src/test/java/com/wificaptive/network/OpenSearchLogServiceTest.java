package com.wificaptive.network;

import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.wificaptive.network.config.OpensearchProperties;
import com.wificaptive.network.dto.AccessLogRetentionDto;
import com.wificaptive.network.dto.OpenSearchStatusDto;
import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.repository.AccessLogRetentionRepository;
import com.wificaptive.network.service.AccessLogRetentionService;
import com.wificaptive.network.service.OpenSearchLogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenSearchLogServiceTest {

    @Mock
    private AccessLogRetentionRepository retentionRepository;

    private HttpServer server;
    private int port;
    private OpenSearchLogService openSearchService;
    private final AtomicReference<String> lastBulkBody = new AtomicReference<>();
    private final AtomicReference<String> lastSearchBody = new AtomicReference<>();
    private final List<String> deletedIndices = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();

        server.createContext("/_index_template/", exchange -> {
            byte[] resp = "{\"acknowledged\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.createContext("/_bulk", exchange -> {
            lastBulkBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"took\":5,\"errors\":false,\"items\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.createContext("/_cluster/health", exchange -> {
            byte[] resp = "{\"status\":\"green\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.createContext("/wifi-access-logs-*/_count", exchange -> {
            byte[] resp = "{\"count\":42}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.createContext("/wifi-access-logs-*/_search", exchange -> {
            lastSearchBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String json = """
                    {
                      "hits": {
                        "total": { "value": 1 },
                        "hits": [
                          {
                            "_source": {
                              "id": 501,
                              "sessionId": 1001,
                              "sessionToken": "tok-os-1",
                              "clientMac": "AA:BB:CC:DD:EE:01",
                              "clientIp": "192.168.80.25",
                              "locationId": 7,
                              "locationName": "NVH So 7",
                              "phoneNumber": "0912345678",
                              "authenticatedAt": "2026-08-15T05:00:00Z",
                              "disconnectedAt": "2026-08-15T06:00:00Z",
                              "durationSeconds": 3600,
                              "bytesIn": 1048576,
                              "bytesOut": 524288,
                              "terminationReason": "EXPIRED",
                              "retainedUntil": "2027-08-15T05:00:00Z",
                              "createdAt": "2026-08-15T05:00:00Z"
                            }
                          }
                        ]
                      }
                    }
                    """;
            byte[] resp = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.createContext("/_cat/indices/", exchange -> {
            String json = "[{\"index\":\"wifi-access-logs-2025.01\"},{\"index\":\"wifi-access-logs-2026.11\"}]";
            byte[] resp = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.createContext("/wifi-access-logs-2025.01", exchange -> {
            if ("DELETE".equalsIgnoreCase(exchange.getRequestMethod())) {
                deletedIndices.add("wifi-access-logs-2025.01");
            }
            byte[] resp = "{\"acknowledged\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(resp); }
        });

        server.start();

        OpensearchProperties props = new OpensearchProperties();
        props.setEnabled(true);
        props.setUris("http://127.0.0.1:" + port);
        props.setIndexPrefix("wifi-access-logs");
        props.setRetentionDays(365);

        openSearchService = new OpenSearchLogService(props, retentionRepository, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
    }

    @Test
    void testBulkIndexSearchStatusAndExpiredIndexCleanup() {
        AccessLogRetention rec = new AccessLogRetention();
        rec.setId(UUID.fromString("00000000-0000-0000-0000-000000000501"));
        rec.setSessionId(UUID.fromString("00000000-0000-0000-0000-000000001001"));
        rec.setSessionToken("tok-os-1");
        rec.setClientMac("AA:BB:CC:DD:EE:01");
        rec.setClientIp("192.168.80.25");
        rec.setLocationId(UUID.fromString("00000000-0000-0000-0000-000000000007"));
        rec.setLocationName("NVH So 7");
        rec.setAuthenticatedAt(Instant.parse("2026-11-15T05:00:00Z"));
        rec.setRetainedUntil(Instant.parse("2027-11-15T05:00:00Z"));

        int indexed = openSearchService.bulkIndexBatch(List.of(rec));
        assertEquals(1, indexed);
        String bulk = lastBulkBody.get();
        assertNotNull(bulk);
        assertTrue(bulk.contains("wifi-access-logs-2026.11"));
        assertTrue(bulk.contains("access-log-501"));
        assertTrue(bulk.contains("AA:BB:CC:DD:EE:01"));

        OpenSearchStatusDto status = openSearchService.getStatus();
        assertTrue(status.enabled());
        assertTrue(status.reachable());
        assertEquals("GREEN", status.clusterStatus());
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000042"), status.indexedDocumentCount());

        Page<AccessLogRetentionDto> page = openSearchService.searchLogs(
                "aa:bb", UUID.fromString("00000000-0000-0000-0000-000000000007"),
                Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-12-31T00:00:00Z"),
                PageRequest.of(0, 10)
        );
        assertEquals(1, page.getTotalElements());
        assertEquals("AA:BB:CC:DD:EE:01", page.getContent().get(0).clientMac());
        assertTrue(lastSearchBody.get().contains("*aa:bb*"));

        int purged = openSearchService.purgeExpiredMonthlyIndices(Instant.parse("2026-12-01T00:00:00Z"));
        assertEquals(1, purged);
        assertEquals(List.of("wifi-access-logs-2025.01"), deletedIndices);
    }

    @Test
    void testAccessLogRetentionService_FallsBackToDbWhenOpenSearchUnreachable() {
        OpensearchProperties brokenProps = new OpensearchProperties();
        brokenProps.setEnabled(true);
        brokenProps.setUris("http://127.0.0.1:1"); // unreachable port
        OpenSearchLogService brokenOs = new OpenSearchLogService(brokenProps, retentionRepository, new ObjectMapper());

        AccessLogRetentionService svc = new AccessLogRetentionService(retentionRepository);
        svc.setOpenSearchLogService(brokenOs);

        when(retentionRepository.searchLogs(any(), any(), any(), any(), any()))
                .thenReturn(Page.empty());

        Page<AccessLogRetentionDto> res = svc.searchLogs("AA:BB", null, null, null, PageRequest.of(0, 10), "AUTO");
        assertNotNull(res);
        assertEquals(0, res.getTotalElements());
    }
}
