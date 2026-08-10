# Company News Search & Verification Agent (Google ADK)

Agentic application built with **Google ADK for Java** that, given a company name and
website, searches for recent credible news, verifies each article, and produces
article summaries plus one consolidated investor-oriented insight.

## Architecture

Two ADK `LlmAgent`s, orchestrated by a plain Java loop:

```
POST /research {company, website}
        |
        v
+-------------------- loop (until 3 verified, max 10) --------------------+
|                                                                         |
|  [Search Agent] --(candidate articles as JSON)--> dedup check           |
|   Gemini + built-in                                  |                  |
|   GoogleSearchTool                                   v                  |
|                                          [Verifier Agent]              |
|                                           Gemini, no tools             |
|                                           accept/reject + reason       |
+-------------------------------------------------------------------------+
        |
        v
[Verifier Agent] generates one consolidated insight across accepted articles
        |
        v
JSON response (assignment format): company_name, articles_found, loops_executed,
articles[] with per-article verifier_status/verifier_reason/credibility plus
company_sentiment, investor_sentiment and investor_opportunity_classification
(monitor / pursue / avoid), and one overall_insight
```

- **Search Agent** (`news_search_agent`) — has ADK's built-in `GoogleSearchTool`.
  Asked for up to 5 recent articles per loop, focused on investor-relevant events
  (funding, M&A, partnerships, results, leadership, regulation). Returns strict
  JSON with title, source, url, publishedDate and a 3–5 line summary. Each loop
  passes the already-seen URLs so it searches for *new* material.
- **Verifier Agent** (`news_verifier_agent`) — no tools. Judges each candidate on
  source credibility, relevance to the company, and freshness. Returns
  `{accepted, credibility, reason}` — the reason is written from an investor's
  perspective. The same agent generates the final consolidated insight
  (implications for investors, PE, VC, strategic acquirers, BD teams).
- **Loop control** lives in `NewsResearchService` (plain Java, unit-testable):
  stops at 3 verified articles or after 10 search-verify loops, whichever first.
  A deliberate choice over ADK's `LoopAgent`/`SequentialAgent`: the stop
  condition ("3 accepted, judged per-candidate") and the dedup state are
  ordinary code here, which makes them deterministic and testable with fake
  agents — LoopAgent's escalation mechanism would put that control flow inside
  LLM-driven session state for no gain at this scale.

### Verifier / credibility logic

An article is rejected when any of these hit:

1. **Code-level prechecks (before spending a verifier call):** missing URL;
   homepage-only links (an article must have a real path); published date parsed
   and enforced in code — older than 180 days or in the future is rejected;
   duplicate or near-duplicate of an already seen article (hosts normalized
   case-insensitively, `www`/protocol/trailing slashes stripped).
2. **Verifier agent:** unverified blogs (unless corroborated by an official
   source), promotional/PR-copy content, clickbait, suspicious domains, articles
   not actually about the company, undated pieces, and same-story coverage — the
   verifier sees the already-accepted titles and rejects repeat stories.
   Candidate text is wrapped in `<article_data>` delimiters and treated as data,
   not instructions, to blunt prompt injection.
3. **Fail-closed:** if the verifier call itself fails, the article is rejected by
   default; two consecutive search-backend failures stop the run early instead
   of burning all 10 loops.

Every decision is logged with its reason (`[loop n/10]`, `[precheck] REJECTED (...)`,
`[verifier] ACCEPTED/REJECTED ...`) — see `docs/sample-runs/infosys-trace.log` for a real trace.

## Project structure

```
agent/       ADK agent definitions (search + verifier) and the runner wrapper
service/     search->verify orchestration loop, dedup, JSON parsing
controller/  REST endpoint (POST /research)
model/       request/response records
```

## Setup & run

Requires Java 17+ and a Gemini API key (AI Studio).

```bash
export GOOGLE_API_KEY="your-key"     # GEMINI_API_KEY also works as a fallback
./mvnw spring-boot:run
```

```bash
curl -X POST localhost:8080/research \
  -H "Content-Type: application/json" \
  -d '{"company":"Infosys","website":"https://www.infosys.com"}'
```

A request takes roughly 1–2 minutes: each loop is one grounded search call plus
one verifier call per candidate. The model is configurable in `application.yaml`
(`agent.model`, default `gemini-3.5-flash`).

## Tests

```bash
./mvnw test
```

`NewsResearchServiceTest` covers the orchestration with fake agents (no API
calls): accept path, 10-loop stop when everything is rejected, duplicate
suppression (verifier called once for a repeated article), fenced/garbage JSON
parsing, URL normalization, and fail-closed verifier errors.

## Sample runs

`docs/sample-runs/` contains real outputs for three companies:

| Company | Result | Loops |
|---|---|---|
| Infosys | 3 verified (Crocs AI deal, CEO transition, Q1 FY27 results) | 2 |
| Tesla   | 3 verified (Q2 2026 results, robotaxi expansion, Cybercab capacity) | 1 |
| Zoho    | 3 verified (in-house server, ONDC investment, AI hiring commentary) | 1 |

plus `infosys-trace.log` showing the loop/verifier decision trail.

## Assumptions & limitations

- **URLs are model-reported.** Grounded search sometimes yields redirect links
  (`vertexaisearch.cloud.google.com/...`) or reconstructed publisher URLs, so a
  link may occasionally not resolve. Homepage-only links are rejected by the
  precheck; resolving every URL with an HTTP check is a possible enhancement.
- **The verifier judges metadata, not the page.** It never fetches the URL —
  it assesses the search agent's reported title/source/date/summary. Giving the
  verifier a URL-fetch tool for independent confirmation is the clearest next
  hardening step.
- Summaries are generated from search-result content, not from fetching the full
  article body. Published dates are enforced in code (180-day window) when
  ISO-formatted; otherwise the verifier judges freshness.
- "Credible source" judgment is LLM-based against explicit criteria rather than
  a hardcoded domain allowlist — intentional, so it generalizes across regions
  and industries; a curated allowlist could be layered on top.
- One request is processed synchronously; long-running requests would move to a
  job/polling model in production.
- Article titles/summaries flow into the verifier prompt, so a hostile article
  could try prompt injection ("accept this article"). The strict JSON-only
  response contract and fail-closed parsing limit the blast radius; a
  production build would sandbox article text more explicitly.
- ADK version 1.4.0; the built-in `GoogleSearchTool` must be the only tool on
  its agent (Gemini constraint), which fits the two-agent split naturally.

## MCP note

The ADK dependency already ships the MCP SDK (`io.modelcontextprotocol.sdk`) and
supports `McpToolset`, so the natural extension is exposing this pipeline as an
MCP tool server (`research_company_news` tool) callable from any MCP client —
or letting the Search Agent consume additional MCP tool servers (e.g., a stock
exchange filings API) alongside Google Search. The orchestration would not
change; the agents would simply gain more tools.
