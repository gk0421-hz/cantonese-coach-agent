package com.gongkun.cantoneseagent.knowledge;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeServiceTest {

    private final KnowledgeService knowledgeService = new KnowledgeService();

    @Test
    void ranksTheMatchingToneNoteFirst() {
        assertThat(knowledgeService.search("第三声中平调为什么容易下滑", 3))
                .isNotEmpty()
                .first()
                .extracting(KnowledgeService.SearchResult::id)
                .isEqualTo("KB-003");
    }

    @Test
    void distinguishesEnteringTonesAndNasalEndings() {
        assertThat(knowledgeService.search("-m 双唇闭合 韵尾", 2))
                .isNotEmpty()
                .first()
                .extracting(KnowledgeService.SearchResult::id)
                .isEqualTo("KB-008");
        assertThat(knowledgeService.search("入声字短促收音", 2))
                .isNotEmpty()
                .first()
                .extracting(KnowledgeService.SearchResult::id)
                .isEqualTo("KB-007");
    }
}
