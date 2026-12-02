package org.aeryzhao.customerservice.repository;

import org.aeryzhao.customerservice.knowledge.KnowledgeDocument;

import java.util.List;
import java.util.Optional;

/**
 * 知识文档仓储：数据库是唯一数据源，应用运行期不再读 data/knowledge 下的文件。
 */
public interface DocumentRepository {

    /** 全部文档，按 id 排序。 */
    List<KnowledgeDocument> loadAll();

    Optional<KnowledgeDocument> findById(String id);

    int count();

    /** 按 id 覆盖写入（存在则更新）。 */
    void upsert(List<KnowledgeDocument> documents);
}
