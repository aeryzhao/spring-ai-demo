package org.aeryzhao.customerservice.knowledge;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkRecordTest {

    private static KnowledgeDocument doc(String id, String content) {
        return new KnowledgeDocument(id, "标题-" + id, "售后服务", "https://example.com/" + id,
                "2026-11-23T10:00:00+08:00", content, id + ".md");
    }

    @Test
    @DisplayName("片段 id 由文档 id 加序号组成，重建时保持稳定")
    void chunkIdsAreStable() {
        List<KnowledgeDocument> documents = List.of(
                doc("a", "第一段。".repeat(200)),
                doc("b", "第二段。".repeat(200)));

        List<KnowledgeIndexService.ChunkRecord> first =
                KnowledgeIndexService.chunkDocuments(documents, 300, 50);
        List<KnowledgeIndexService.ChunkRecord> second =
                KnowledgeIndexService.chunkDocuments(documents, 300, 50);

        assertThat(first).isNotEmpty();
        assertThat(first).extracting(KnowledgeIndexService.ChunkRecord::chunkId)
                .isEqualTo(second.stream().map(KnowledgeIndexService.ChunkRecord::chunkId).toList());
        assertThat(first).extracting(KnowledgeIndexService.ChunkRecord::chunkId)
                .doesNotHaveDuplicates()
                .allSatisfy(chunkId -> assertThat(chunkId).matches("^[ab]#\\d+$"));
    }

    @Test
    @DisplayName("切片继承文档的标题、分类与来源，正文只做空白规范化")
    void chunkCarriesDocumentMetadata() {
        KnowledgeDocument document = doc("policy", "# 退货政策\n\n自签收之日起七日内可退货。");

        List<KnowledgeIndexService.ChunkRecord> chunks =
                KnowledgeIndexService.chunkDocuments(List.of(document), 600, 100);

        assertThat(chunks).hasSize(1);
        KnowledgeIndexService.ChunkRecord chunk = chunks.getFirst();
        assertThat(chunk.docId()).isEqualTo("policy");
        assertThat(chunk.title()).isEqualTo("标题-policy");
        assertThat(chunk.category()).isEqualTo("售后服务");
        assertThat(chunk.source()).isEqualTo("https://example.com/policy");
        // 切块器按段落重组并压缩空行，因此校验正文内容而不是逐字符相等。
        assertThat(chunk.text()).contains("# 退货政策").contains("自签收之日起七日内可退货。");
        assertThat(chunk.text()).doesNotContain("标题：");
    }
}
