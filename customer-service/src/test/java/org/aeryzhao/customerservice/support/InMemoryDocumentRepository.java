package org.aeryzhao.customerservice.support;

import org.aeryzhao.customerservice.knowledge.KnowledgeDocument;
import org.aeryzhao.customerservice.repository.DocumentRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 测试用的内存文档仓储。
 */
public class InMemoryDocumentRepository implements DocumentRepository {

    private final Map<String, KnowledgeDocument> documents = new LinkedHashMap<>();

    @Override
    public List<KnowledgeDocument> loadAll() {
        return documents.values().stream()
                .sorted((left, right) -> left.id().compareTo(right.id()))
                .toList();
    }

    @Override
    public Optional<KnowledgeDocument> findById(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(documents.get(id));
    }

    @Override
    public int count() {
        return documents.size();
    }

    @Override
    public void upsert(List<KnowledgeDocument> items) {
        for (KnowledgeDocument document : new ArrayList<>(items)) {
            documents.put(document.id(), document);
        }
    }
}
