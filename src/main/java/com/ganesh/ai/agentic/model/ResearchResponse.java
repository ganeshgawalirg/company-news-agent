package com.ganesh.ai.agentic.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResearchResponse(
        @JsonProperty("company_name") String companyName,
        @JsonProperty("articles_found") int articlesFound,
        @JsonProperty("loops_executed") int loopsExecuted,
        List<ArticleResult> articles,
        @JsonProperty("overall_insight") String overallInsight,
        String note) {
}
