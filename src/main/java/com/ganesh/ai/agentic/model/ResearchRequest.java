package com.ganesh.ai.agentic.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResearchRequest(@NotBlank @Size(max = 200) String company,
                              @Size(max = 300) String website) {
}
