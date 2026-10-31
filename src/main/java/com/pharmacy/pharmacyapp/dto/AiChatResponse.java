package com.pharmacy.pharmacyapp.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiChatResponse {
    private boolean success;
    private String reply;
    private String intent;
    private List<String> suggestions;
    private String disclaimer;
    private String modelUsed;
}
