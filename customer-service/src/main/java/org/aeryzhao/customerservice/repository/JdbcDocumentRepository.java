package org.aeryzhao.customerservice.repository;

import org.aeryzhao.customerservice.db.SchemaInitializer;
import org.aeryzhao.customerservice.knowledge.KnowledgeDocument;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * 知识文档的 PostgreSQL 实现。
 */
@Repository
public class JdbcDocumentRepository implements DocumentRepository {

    private static final String COLUMNS = "id, title, category, source, fetched_at, content";

    private static final RowMapper<KnowledgeDocument> ROW_MAPPER = (rs, rowNum) -> new KnowledgeDocument(
            rs.getString("id"),
            rs.getString("title"),
            rs.getString("category"),
            rs.getString("source"),
            rs.getString("fetched_at"),
            rs.getString("content"),
            // 文档已不落盘，文件名只为兼容既有记录结构，统一用 id + .md 表示来源标识
            rs.getString("id") + ".md");

    private final JdbcTemplate jdbcTemplate;

    public JdbcDocumentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<KnowledgeDocument> loadAll() {
        return jdbcTemplate.query("SELECT " + COLUMNS + " FROM " + SchemaInitializer.DOCUMENT_TABLE + " ORDER BY id",
                ROW_MAPPER);
    }

    @Override
    public Optional<KnowledgeDocument> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return jdbcTemplate.query("SELECT " + COLUMNS + " FROM " + SchemaInitializer.DOCUMENT_TABLE + " WHERE id = ?",
                        ROW_MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public int count() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + SchemaInitializer.DOCUMENT_TABLE, Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public void upsert(List<KnowledgeDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }
        String sql = """
                INSERT INTO %s (id, title, category, source, fetched_at, content, content_hash, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (id) DO UPDATE SET
                    title = EXCLUDED.title,
                    category = EXCLUDED.category,
                    source = EXCLUDED.source,
                    fetched_at = EXCLUDED.fetched_at,
                    content = EXCLUDED.content,
                    content_hash = EXCLUDED.content_hash,
                    updated_at = NOW()
                """.formatted(SchemaInitializer.DOCUMENT_TABLE);
        jdbcTemplate.batchUpdate(sql, documents, documents.size(), (ps, document) -> {
            ps.setString(1, document.id());
            ps.setString(2, document.title());
            ps.setString(3, document.category());
            ps.setString(4, document.source());
            ps.setString(5, document.fetchedAt());
            ps.setString(6, document.content());
            ps.setString(7, contentHash(document.content()));
        });
    }

    static String contentHash(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((content == null ? "" : content).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 不支持 SHA-256", e);
        }
    }
}
