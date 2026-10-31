package com.pharmacy.pharmacyapp.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class AiChatRequest {
    private String message;
    private String contextRole; // "CUSTOMER" or "STAFF" or "ADMIN"
    private String conversationId;
}
