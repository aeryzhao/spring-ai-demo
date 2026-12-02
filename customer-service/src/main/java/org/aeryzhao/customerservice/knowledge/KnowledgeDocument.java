package org.aeryzhao.customerservice.knowledge;

/**
 * 知识库中的一篇文档（存于 customer_service_document 表）。
 *
 * @param id        文档 id，取自 front matter 或文件名
 * @param title     标题
 * @param category  分类
 * @param source    原始网页地址
 * @param fetchedAt 抓取时间
 * @param content   Markdown 正文（已去掉 front matter）
 * @param fileName  来源文件名标识（历史兼容，数据库里用 id + .md 表示）
 */
public record KnowledgeDocument(
        String id,
        String title,
        String category,
        String source,
        String fetchedAt,
        String content,
        String fileName) {
}
