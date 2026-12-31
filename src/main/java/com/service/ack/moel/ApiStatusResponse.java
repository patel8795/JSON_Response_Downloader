package com.service.ack.moel;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.nio.file.Path;

@Data
@AllArgsConstructor
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiStatusResponse {

    private String validationStatus;
    private String message;
    private String errorMessage;
    private String uniqueId;
    private String senderId;
    private String responseDesc;
    private String messageId;
    private Path path;
    public ApiStatusResponse(String validationStatus, String message, String errorMessage, String uniqueId, String senderId){
        this.validationStatus=validationStatus;
        this.message=message;
        this.errorMessage=errorMessage;
        this.uniqueId=uniqueId;
        this.senderId=senderId;
    }
}
