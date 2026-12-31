package com.service.ack.service;

import com.service.ack.moel.ApiAckDetails;
import com.service.ack.moel.ApiStatusResponse;
import org.springframework.http.ResponseEntity;

import java.util.Map;

public interface ApiService {
    public ResponseEntity<ApiStatusResponse> downloadAckFile(ApiAckDetails payload, Map<String, String> header) throws Exception;
}
