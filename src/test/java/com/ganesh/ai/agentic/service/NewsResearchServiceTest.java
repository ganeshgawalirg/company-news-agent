package com.ganesh.ai.agentic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ganesh.ai.agentic.agent.AgentClient;
import com.ganesh.ai.agentic.model.ResearchResponse;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class NewsResearchServiceTest {

    private static final String RECENT = LocalDate.now().minusDays(5).toString();

    private static final String ONE_ARTICLE = """
            [{"title":"Acme raises $50M","source":"Reuters","url":"https://reuters.com/biz/acme-50m",
              "publishedDate":"%s","summary":"Acme raised a $50M round led by BigFund."}]""".formatted(RECENT);

    private static final String THREE_ARTICLES = """
            [{"title":"Acme raises $50M","source":"Reuters","url":"https://reuters.com/biz/acme-50m",
              "publishedDate":"%s","summary":"s1"},
             {"title":"Acme partners with MegaCorp","source":"Bloomberg","url":"https://bloomberg.com/n/acme-mega",
              "publishedDate":"%s","summary":"s2"},
             {"title":"Acme Q2 results beat estimates","source":"Mint","url":"https://livemint.com/co/acme-q2",
              "publishedDate":"%s","summary":"s3"}]""".formatted(RECENT, RECENT, RECENT);

    private static final String ACCEPT = """
            {"accepted": true, "credibility": "high", "reason": "Reputable source, material event.",
             "company_sentiment": "Positive", "investor_sentiment": "Positive", "opportunity": "pursue"}""";

    private static final String REJECT = """
            {"accepted": false, "credibility": "low", "reason": "Unverified blog."}""";

    // verifier fake: verdict for verification prompts, plain text for the insight prompt
    private AgentClient verifier(String verdict) {
        return prompt -> prompt.contains("consolidated insight") ? "Overall insight text." : verdict;
    }

    @Test
    void stopsInFirstLoopOnceThreeArticlesAreVerified() {
        NewsResearchService service =
                new NewsResearchService(p -> THREE_ARTICLES, verifier(ACCEPT));

        ResearchResponse result = service.research("Acme", "acme.com");

        assertEquals(3, result.articlesFound());
        assertEquals(1, result.loopsExecuted());
        assertEquals("Overall insight text.", result.overallInsight());
        assertEquals("accepted", result.articles().get(0).verifierStatus());
        assertEquals("pursue", result.articles().get(0).investorOpportunityClassification());
        assertEquals("Positive", result.articles().get(0).companySentiment());
    }

    @Test
    void stopsAfterMaxLoopsWhenEverythingIsRejected() {
        int[] verifierCalls = {0};
        AgentClient verify = prompt -> {
            if (prompt.contains("consolidated insight")) {
                return "insight";
            }
            verifierCalls[0]++;
            return REJECT;
        };
        NewsResearchService service = new NewsResearchService(p -> ONE_ARTICLE, verify);

        ResearchResponse result = service.research("Acme", "acme.com");

        assertEquals(10, result.loopsExecuted());
        assertTrue(result.articles().isEmpty());
        assertTrue(result.note().contains("0 verified"));
        // same article every loop: verified once, then rejected as duplicate by the precheck
        assertEquals(1, verifierCalls[0]);
    }

    @Test
    void staleAndHomepageArticlesNeverReachTheVerifier() {
        String bad = """
                [{"title":"Old news","source":"Reuters","url":"https://reuters.com/biz/old",
                  "publishedDate":"2024-01-01","summary":"stale"},
                 {"title":"Homepage only","source":"Mint","url":"https://livemint.com/",
                  "publishedDate":"%s","summary":"no article link"}]""".formatted(RECENT);
        int[] verifierCalls = {0};
        AgentClient verify = prompt -> {
            if (!prompt.contains("consolidated insight")) {
                verifierCalls[0]++;
            }
            return ACCEPT;
        };
        NewsResearchService service = new NewsResearchService(p -> bad, verify);

        ResearchResponse result = service.research("Acme", "acme.com");

        assertTrue(result.articles().isEmpty());
        assertEquals(0, verifierCalls[0]);
    }

    @Test
    void backendFailureStopsEarlyInsteadOfBurningAllLoops() {
        AgentClient brokenSearch = p -> {
            throw new RuntimeException("search backend down");
        };
        NewsResearchService service = new NewsResearchService(brokenSearch, verifier(ACCEPT));

        ResearchResponse result = service.research("Acme", "acme.com");

        assertTrue(result.articles().isEmpty());
        assertEquals(2, result.loopsExecuted());
    }

    @Test
    void parsesJsonWrappedInFencesAndCitationNoise() {
        NewsResearchService service = new NewsResearchService(p -> "", p -> "");
        String fenced = "```json\n" + ONE_ARTICLE + "\n```";
        String withCitations = "Based on sources [1] and [2]:\n" + ONE_ARTICLE + "\nHope this helps [3].";

        assertEquals(1, service.parseArticles(fenced).size());
        assertEquals(1, service.parseArticles(withCitations).size());
        assertEquals("Acme raises $50M", service.parseArticles(withCitations).get(0).title());
    }

    @Test
    void extraJsonFieldsFromTheModelAreTolerated() {
        NewsResearchService service = new NewsResearchService(p -> "", p -> "");
        String withExtras = """
                [{"title":"T","source":"S","url":"https://x.com/a","publishedDate":"%s",
                  "summary":"sum","snippet":"unexpected","score":0.9}]""".formatted(RECENT);

        assertEquals(1, service.parseArticles(withExtras).size());
    }

    @Test
    void garbageSearchOutputMeansNoCandidates() {
        NewsResearchService service = new NewsResearchService(p -> "", p -> "");

        assertTrue(service.parseArticles("sorry, no results found").isEmpty());
        assertTrue(service.parseArticles(null).isEmpty());
        assertTrue(service.parseArticles("[]").isEmpty());
    }

    @Test
    void urlNormalizationCatchesNearDuplicates() {
        assertEquals(NewsResearchService.normalizeUrl("https://www.reuters.com/acme-50m/"),
                NewsResearchService.normalizeUrl("http://reuters.com/acme-50m"));
        // hosts fold case, article paths keep it
        assertTrue(!NewsResearchService.normalizeUrl("https://site.com/News/A1")
                .equals(NewsResearchService.normalizeUrl("https://site.com/news/a1")));
    }

    @Test
    void freshnessChecks() {
        assertEquals(null, NewsResearchService.checkFreshness(RECENT));
        assertEquals(null, NewsResearchService.checkFreshness("July 2026")); // unparseable -> verifier decides
        assertTrue(NewsResearchService.checkFreshness("2024-01-01").contains("older"));
        assertTrue(NewsResearchService.checkFreshness(LocalDate.now().plusDays(30).toString())
                .contains("future"));
    }

    @Test
    void failedVerifierRejectsByDefault() {
        AgentClient broken = prompt -> {
            if (prompt.contains("consolidated insight")) {
                return "insight";
            }
            throw new RuntimeException("model down");
        };
        NewsResearchService service = new NewsResearchService(p -> ONE_ARTICLE, broken);

        ResearchResponse result = service.research("Acme", "acme.com");

        assertTrue(result.articles().isEmpty());
        assertTrue(result.note().contains("0 verified"));
    }
}
