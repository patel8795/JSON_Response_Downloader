package com.service.ack.controller;

import com.service.ack.moel.ApiAckDetails;
import com.service.ack.moel.ApiStatusResponse;
import com.service.ack.service.ApiServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Slf4j
@RequiredArgsConstructor
public class OpenAPIController {

    private final ApiServiceImpl apiService;
    private final String STATUS_FAILURE = "Fail";
    //@Operation(summary = "Api for client", description = "It accepts ApiAckDetails as an input and generate response for meta & download ACK file")
    @PostMapping(path = "/api/ack/download", consumes = MediaType.APPLICATION_JSON_VALUE, produces = "multipart/mixed")
    public ResponseEntity<ApiStatusResponse> processClientRequest(@RequestBody ApiAckDetails request,
                                                                  @RequestHeader Map<String, String> headers) throws Exception {
        try {
            log.info("process client request {}", request);
            return apiService.downloadAckFile(request, headers);
        } catch (Exception e) {
            log.error("Exception in processJsonFile: {}", e.getMessage(), e);
            return ResponseEntity
                    .ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ApiStatusResponse(STATUS_FAILURE, null, e.getMessage(), request.getUniqueId(), request.getSenderId()));
        }

    }
}
