package com.ganesh.ai.agentic.agent;

/**
 * Thin abstraction over an agent call so the orchestration loop
 * can be unit-tested without hitting the real ADK/Gemini.
 */
@FunctionalInterface
public interface AgentClient {

    String run(String prompt);
}
