package com.service.ack.service;

import com.service.ack.moel.ApiAckDetails;
import com.service.ack.moel.ApiStatusResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.fileupload.MultipartStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class ApiServiceImpl implements ApiService {
    private final String upstreamUrl = "https://cisapi.icegate.gov.in/jsonfiling/v1.0/api/outbound/getAck"; // your server endpoint
    private final Path downloadDir = Paths.get("rander/test/download");
    private final String TOKEN_FLAG = "tokenflage";
    private final String TOKEN = "token";
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    // ----------------- helpers -----------------
    private static String stripQuotes(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")) {
            return t.substring(1, t.length() - 1);
        }
        return t;
    }

    public ResponseEntity<ApiStatusResponse> downloadAckFile(ApiAckDetails payload, Map<String, String> header) throws Exception {

        try {
            log.info("downloadAckFile called in ApiFilingServiceImpl :: {}", payload);

            Files.createDirectories(downloadDir);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            headers.setAccept(Arrays.asList(
                    MediaType.parseMediaType("multipart/mixed"),
                    MediaType.MULTIPART_FORM_DATA,
                    MediaType.APPLICATION_JSON
            ));

            headers.set(TOKEN_FLAG, header.get(TOKEN_FLAG));
            headers.set(TOKEN, header.get(TOKEN));

            log.info("Calling upstream API :: {}", upstreamUrl);

            return restClient
                    .post()
                    .uri(upstreamUrl)
                    .headers(h -> h.addAll(headers))
                    .body(os -> objectMapper.writeValue(os, payload))
                    .exchange((request, response) -> {

                        log.info("Upstream HTTP status: {}", response.getStatusCode());

                        if (response.getStatusCode().isError()) {
                            throw response.createException();
                        }

                        ApiStatusResponse apiResponse =
                                readAckResponse(response, downloadDir);

                        return ResponseEntity
                                .status(response.getStatusCode())
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(apiResponse);
                    });

        } catch (Exception e) {
            log.error("Error while calling downloadAckFile API", e);

            throw new RuntimeException(
                    "Failed to POST and download ZIP: " + e.getMessage(), e);
        }
    }


    private ApiStatusResponse readAckResponse(ClientHttpResponse response, Path downloadDir) throws IOException {

        log.info("Reading upstream response");
        MediaType ct = response.getHeaders().getContentType();
        log.info("Response Content-Type: {}", ct);

        // CASE 1: Plain JSON response
        if (ct == null || !"multipart".equalsIgnoreCase(ct.getType())) {

            byte[] responseBytes = response.getBody().readAllBytes();

            if (responseBytes.length == 0) {
                throw new IllegalStateException(
                        "Empty response received from upstream API");
            }

            String body = new String(
                    responseBytes,
                    StandardCharsets.UTF_8
            );

            log.info("Upstream JSON response: {}",
                    body.substring(0, Math.min(body.length(), 1000)));

            return objectMapper.readValue(
                    body,
                    ApiStatusResponse.class
            );
        }

        // CASE 2: Multipart response

        String boundary = ct.getParameter("boundary");

        if (!org.springframework.util.StringUtils.hasText(boundary)) {
            throw new IllegalStateException(
                    "Missing boundary in Content-Type: " + ct);
        }

        boundary = stripQuotes(boundary);

        String topLevelCD = response.getHeaders()
                .getFirst(HttpHeaders.CONTENT_DISPOSITION);

        MultipartStream multipartStream = new MultipartStream(
                response.getBody(),
                boundary.getBytes(StandardCharsets.ISO_8859_1),
                16 * 1024,
                null
        );

        boolean hasNext = multipartStream.skipPreamble();

        int partIdx = 0;

        ApiStatusResponse meta = null;
        Path savedPath = null;

        while (hasNext) {

            partIdx++;

            String rawHeaders = multipartStream.readHeaders();

            Map<String, String> partHeaders = parseHeaders(rawHeaders);

            log.info("Part #{} headers:\n{}", partIdx, rawHeaders.trim());

            String contentDisp = partHeaders.getOrDefault(
                    "Content-Disposition", "");

            String lower = contentDisp.toLowerCase(Locale.ROOT);

            // Meta JSON part
            if (lower.contains("name=\"meta\"")) {

                ByteArrayOutputStream bos = new ByteArrayOutputStream();

                multipartStream.readBodyData(bos);

                meta = objectMapper.readValue(
                        bos.toByteArray(),
                        ApiStatusResponse.class
                );

            }
            // ZIP/file part
            else if (lower.contains("filename=")) {

                String fileName = sanitizeFilename(firstNonBlank(
                        extractFilename(contentDisp),
                        extractFilename(topLevelCD),
                        defaultZipName()
                ));

                savedPath = downloadDir.resolve(fileName).normalize();

                // Prevent path traversal
                if (!savedPath.startsWith(downloadDir.normalize())) {
                    throw new SecurityException(
                            "Illegal filename/path: " + fileName);
                }

                try (OutputStream fos = Files.newOutputStream(
                        savedPath,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING)) {

                    multipartStream.readBodyData(fos);
                }

                log.info("File downloaded successfully: {}", savedPath);

            } else {

                multipartStream.discardBodyData();
            }

            hasNext = multipartStream.readBoundary();
        }

        if (meta == null) {
            throw new IllegalStateException(
                    "Meta JSON part not found in multipart response.");
        }

        if (savedPath == null) {
            throw new IllegalStateException(
                    "ZIP/file part not found in multipart response.");
        }

        meta.setPath(savedPath.toAbsolutePath());

        return meta;
    }


    private String safePreviewBody(InputStream body) {
        try {
            if (body == null) {
                return "<no body>";
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n, total = 0;
            while ((n = body.read(buf)) != -1 && total < 4096) {
                bos.write(buf, 0, n);
                total += n;
            }
            return bos.toString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "<unreadable: " + e.getMessage() + ">";
        }
    }

    private String sanitizeFilename(String name) {
        String base = Paths.get(name).getFileName().toString();
        // Replace control & path chars and Windows-reserved chars
        base = base.replaceAll("[\\r\\n\\t\\\\/\\u0000]", "_");
        base = base.replaceAll("[:*?\"<>|]", "_");
        // Collapse multiple underscores and trim
        base = base.replaceAll("_+", "_").replaceAll("^_+|_+$", "");
        return base.isEmpty() ? "file" : base;
    }

    // filename=...
    private String extractFilename(String contentDisposition) {
        if (contentDisposition == null) {
            return null;
        }
        for (String token : contentDisposition.split(";")) {
            String t = token.trim();
            if (t.toLowerCase(Locale.ROOT).startsWith("filename=")) {
                String val = t.substring("filename=".length()).trim();
                if (val.startsWith("\"") && val.endsWith("\"") && val.length() > 1) {
                    val = val.substring(1, val.length() - 1);
                }
                return val;
            }
        }
        return null;
    }


    private String firstNonBlank(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private String defaultZipName() {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        return "download-" + ts + ".zip";
    }

    private Map<String, String> parseHeaders(String headersStr) {
        Map<String, String> map = new HashMap<>();
        String[] lines = headersStr.split("\\r?\\n");
        for (String line : lines) {
            int idx = line.indexOf(':');
            if (idx > 0) {
                String k = line.substring(0, idx).trim();
                String v = line.substring(idx + 1).trim();
                map.put(k, v);
            }
        }
        return map;
    }
}
