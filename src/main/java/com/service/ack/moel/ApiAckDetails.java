package com.service.ack.moel;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ApiAckDetails {

    private  String uniqueId;

    private String senderId;

    private String messageId;

    private String fileName;
}
