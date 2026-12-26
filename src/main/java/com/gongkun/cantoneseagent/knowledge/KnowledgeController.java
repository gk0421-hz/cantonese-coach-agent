package com.gongkun.cantoneseagent.knowledge;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @GetMapping("/search")
    public List<KnowledgeService.SearchResult> search(
            @RequestParam("q") String query,
            @RequestParam(value = "limit", defaultValue = "3") int limit) {
        return knowledgeService.search(query, limit);
    }
}
