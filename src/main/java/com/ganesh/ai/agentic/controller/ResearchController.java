package com.ganesh.ai.agentic.controller;

import com.ganesh.ai.agentic.model.ResearchRequest;
import com.ganesh.ai.agentic.model.ResearchResponse;
import com.ganesh.ai.agentic.service.NewsResearchService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ResearchController {

    private final NewsResearchService researchService;

    public ResearchController(NewsResearchService researchService) {
        this.researchService = researchService;
    }

    @PostMapping("/research")
    public ResearchResponse research(@Valid @RequestBody ResearchRequest request) {
        String website = request.website() == null ? "unknown" : request.website();
        return researchService.research(request.company(), website);
    }
}
