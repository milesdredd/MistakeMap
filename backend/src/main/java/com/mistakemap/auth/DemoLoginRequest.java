package com.mistakemap.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DemoLoginRequest(
        @NotBlank @Size(max = 50) String username
) {
}
