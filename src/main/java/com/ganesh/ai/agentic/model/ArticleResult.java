package com.ganesh.ai.agentic.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ArticleResult(
        String title,
        String source,
        String url,
        @JsonProperty("published_date") String publishedDate,
        String summary,
        @JsonProperty("verifier_status") String verifierStatus,
        @JsonProperty("verifier_reason") String verifierReason,
        String credibility,
        @JsonProperty("company_sentiment") String companySentiment,
        @JsonProperty("investor_sentiment") String investorSentiment,
        @JsonProperty("investor_opportunity_classification") String investorOpportunityClassification) {
}
