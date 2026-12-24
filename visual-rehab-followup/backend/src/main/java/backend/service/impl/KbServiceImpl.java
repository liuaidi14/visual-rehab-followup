package backend.service.impl;

import backend.config.AiProperties;
import backend.config.KbVectorProperties;
import backend.dto.KbChunkVO;
import backend.dto.PageResult;
import backend.entity.AiFaq;
import backend.entity.KbChunk;
import backend.entity.KbDocument;
import backend.mapper.AiFaqMapper;
import backend.mapper.KbChunkMapper;
import backend.mapper.KbDocumentMapper;
import backend.service.KbService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 知识库导入与向量同步。
 *
 * <p>源文本/元数据始终以 MySQL kb_chunks 为准，pgvector 只保存向量；任何一侧损坏，
 * 另一侧都能通过 reindexAll / 重新导入恢复。向量按 {@code embed-batch-size} 分批调用
 * （DashScope embedding 单次批量上限内），避免一次塞 80+ 条触发 400。</p>
 */
@Service
public class KbServiceImpl implements KbService {

    private static final Logger log = LoggerFactory.getLogger(KbServiceImpl.class);
    private static final String KB_CODE = "rehab";

    @Autowired
    private KbDocumentMapper docMapper;

    @Autowired
    private KbChunkMapper chunkMapper;

    @Autowired
    private AiFaqMapper faqMapper;

    @Autowired(required = false)
    private VectorStore kbVectorStore;

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    private KbVectorProperties vectorProperties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    // ==========================================================
    // 导入 / 重建
    // ==========================================================

    @Override
    public Map<String, Object> importJsonl(String jsonl) {
        if (!StringUtils.hasText(jsonl)) {
            throw new RuntimeException("JSONL 内容为空");
        }
        List<JsonNode> rows = new ArrayList<>();
        int lineNo = 0;
        for (String line : jsonl.split("\\r?\\n")) {
            lineNo++;
            String s = line.trim();
            if (s.isEmpty()) {
                continue;
            }
            try {
                rows.add(objectMapper.readTree(s));
            } catch (Exception e) {
                throw new RuntimeException("第 " + lineNo + " 行 JSON 解析失败：" + e.getMessage());
            }
        }
        if (rows.isEmpty()) {
            throw new RuntimeException("没有可导入的 JSONL 行");
        }

        int created = 0, updated = 0, unchanged = 0;
        List<Long> createdIds = new ArrayList<>();
        List<Long> pendingIds = new ArrayList<>();
        Map<String, Integer> docCounts = new LinkedHashMap<>();
        Map<String, Long> docIds = new LinkedHashMap<>();
        Map<String, Long> faqCache = new HashMap<>();

        for (JsonNode row : rows) {
            String docCode = text(row, "doc_code");
            int chunkNo = row.path("chunk_no").asInt(0);
            String content = text(row, "content");
            if (docCode == null || content == null || content.isBlank()) {
                throw new RuntimeException("JSONL 行缺少 doc_code 或 content");
            }
            KbDocument doc = ensureDoc(docCode, row);
            docIds.put(docCode, doc.getId());
            docCounts.merge(docCode, 1, Integer::sum);

            Long faqId = null;
            String faqQuestion = text(row, "faq_question");
            if (faqQuestion != null && !faqQuestion.isBlank()) {
                faqId = faqCache.computeIfAbsent(faqQuestion, q -> findFaqId(q));
            }

            KbChunk existing = chunkMapper.selectOne(new LambdaQueryWrapper<KbChunk>()
                    .eq(KbChunk::getDocId, doc.getId())
                    .eq(KbChunk::getChunkNo, chunkNo)
                    .last("LIMIT 1"));
            KbChunk target = existing == null ? new KbChunk() : existing;
            boolean changed = existing == null || !Objects.equals(existing.getContent(), content)
                    || !Objects.equals(existing.getQaCode(), text(row, "qa_code"))
                    || !Objects.equals(existing.getQuestion(), text(row, "question"))
                    || !Objects.equals(existing.getEvidence(), text(row, "evidence"))
                    || !Objects.equals(existing.getStage(), text(row, "stage"))
                    || !Objects.equals(existing.getAgeMinMonths(), row.path("age_min_months").asInt(0))
                    || !Objects.equals(existing.getAgeMaxMonths(), row.path("age_max_months").asInt(72))
                    || !Objects.equals(existing.getIntent(), text(row, "intent"))
                    || !Objects.equals(existing.getRiskHint(), text(row, "risk_hint"))
                    || !Objects.equals(existing.getDiseaseTags(), text(row, "disease_tags"))
                    || !Objects.equals(existing.getSourceTitle(), text(row, "source_title"));

            if (existing != null && !changed) {
                unchanged++;
                if (existing.getEnabled() != null && existing.getEnabled() == 1
                        && (existing.getVectorStatus() == null || existing.getVectorStatus() != 1)) {
                    pendingIds.add(existing.getId());
                }
                continue;
            }

            target.setDocId(doc.getId());
            target.setChunkNo(chunkNo);
            target.setChunkType(orDefault(text(row, "chunk_type"), "paragraph"));
            target.setQaCode(text(row, "qa_code"));
            target.setFaqId(faqId);
            target.setQuestion(text(row, "question"));
            target.setContent(content);
            target.setEvidence(text(row, "evidence"));
            target.setStage(text(row, "stage"));
            target.setAgeRange(text(row, "age_range"));
            target.setAgeMinMonths(row.path("age_min_months").asInt(0));
            target.setAgeMaxMonths(row.path("age_max_months").asInt(72));
            target.setIntent(text(row, "intent"));
            target.setRiskHint(text(row, "risk_hint"));
            target.setDiseaseTags(text(row, "disease_tags"));
            target.setSourceTitle(text(row, "source_title"));
            target.setSourceUrl(text(row, "source_url"));
            if (target.getEnabled() == null) {
                target.setEnabled(1);
            }
            target.setVectorStatus(existing == null ? 0 : 2);
            target.setUpdateTime(LocalDateTime.now());
            if (existing == null) {
                target.setCreateTime(LocalDateTime.now());
                chunkMapper.insert(target);
                created++;
                createdIds.add(target.getId());
            } else {
                chunkMapper.updateById(target);
                updated++;
            }
            pendingIds.add(target.getId());
        }

        // 回写文档 chunk 数（以库内实际条数为准，避免增量导入只含部分块时把总数写小）
        for (Map.Entry<String, Long> e : docIds.entrySet()) {
            Long actual = chunkMapper.selectCount(new LambdaQueryWrapper<KbChunk>()
                    .eq(KbChunk::getDocId, e.getValue()));
            KbDocument upd = new KbDocument();
            upd.setId(e.getValue());
            upd.setChunkCount(actual == null ? 0 : actual.intValue());
            upd.setUpdateTime(LocalDateTime.now());
            docMapper.updateById(upd);
        }

        SyncResult sync = syncChunks(pendingIds);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lines", rows.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("unchanged", unchanged);
        result.put("docs", docIds.size());
        result.put("embedded", sync.embedded);
        result.put("failed", sync.failed);
        result.put("vectorEnabled", kbVectorStore != null);
        result.put("message", kbVectorStore == null
                ? "已写入 MySQL；当前未启用向量库（kb.vector.enabled=false 或无 Key），启用后请点“重建索引”"
                : "已写入 MySQL 并同步向量库");
        return result;
    }

    @Override
    public Map<String, Object> reindexAll() {
        Map<String, Object> result = new LinkedHashMap<>();
        if (kbVectorStore == null) {
            result.put("embedded", 0);
            result.put("failed", 0);
            result.put("message", "向量库未启用（kb.vector.enabled=false 或无 Key），未执行重建");
            return result;
        }
        // 1. 清空知识库向量（所有文档 metadata 带 kbCode=rehab）
        try {
            kbVectorStore.delete(new FilterExpressionBuilder().eq("kbCode", KB_CODE).build());
        } catch (Exception e) {
            log.warn("清空向量失败（继续全量重建）：{}", e.getMessage());
        }
        // 2. 所有启用中的 chunk 置为待同步并重嵌
        chunkMapper.update(null, new LambdaUpdateWrapper<KbChunk>()
                .eq(KbChunk::getEnabled, 1)
                .set(KbChunk::getVectorStatus, 0));
        List<KbChunk> enabled = chunkMapper.selectList(new LambdaQueryWrapper<KbChunk>()
                .eq(KbChunk::getEnabled, 1)
                .orderByAsc(KbChunk::getId));
        List<Long> ids = enabled.stream().map(KbChunk::getId).collect(Collectors.toList());
        SyncResult sync = syncChunks(ids);
        result.put("total", ids.size());
        result.put("embedded", sync.embedded);
        result.put("failed", sync.failed);
        result.put("message", sync.failed > 0 ? "部分 chunk 向量化失败，详见后端日志" : "重建完成");
        return result;
    }

    // ==========================================================
    // 查询 / 维护
    // ==========================================================

    @Override
    public List<KbDocument> listDocs() {
        return docMapper.selectList(new LambdaQueryWrapper<KbDocument>().orderByAsc(KbDocument::getId));
    }

    @Override
    public PageResult<KbChunkVO> pageChunks(Integer pageNum, Integer pageSize, String keyword,
                                            String docCode, Integer vectorStatus, Integer enabled) {
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 100);

        LambdaQueryWrapper<KbChunk> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(docCode)) {
            KbDocument doc = docMapper.selectOne(new LambdaQueryWrapper<KbDocument>()
                    .eq(KbDocument::getDocCode, docCode.trim()).last("LIMIT 1"));
            if (doc == null) {
                return PageResult.of(pn, ps, 0L, Collections.emptyList());
            }
            wrapper.eq(KbChunk::getDocId, doc.getId());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(KbChunk::getContent, kw).or().like(KbChunk::getQuestion, kw)
                    .or().like(KbChunk::getQaCode, kw).or().like(KbChunk::getIntent, kw));
        }
        if (vectorStatus != null) {
            wrapper.eq(KbChunk::getVectorStatus, vectorStatus);
        }
        if (enabled != null) {
            wrapper.eq(KbChunk::getEnabled, enabled);
        }
        wrapper.orderByAsc(KbChunk::getDocId).orderByAsc(KbChunk::getChunkNo);

        PageHelper.startPage(pn, ps);
        List<KbChunk> list = chunkMapper.selectList(wrapper);
        PageInfo<KbChunk> pageInfo = new PageInfo<>(list);

        Map<Long, KbDocument> docs = docMapper.selectList(null).stream()
                .collect(Collectors.toMap(KbDocument::getId, d -> d, (a, b) -> a));
        List<KbChunkVO> voList = new ArrayList<>();
        for (KbChunk c : list) {
            KbChunkVO vo = new KbChunkVO();
            vo.setId(c.getId());
            vo.setDocId(c.getDocId());
            KbDocument d = docs.get(c.getDocId());
            if (d != null) {
                vo.setDocCode(d.getDocCode());
                vo.setDocTitle(d.getTitle());
            }
            vo.setChunkNo(c.getChunkNo());
            vo.setChunkType(c.getChunkType());
            vo.setQaCode(c.getQaCode());
            vo.setFaqId(c.getFaqId());
            vo.setQuestion(c.getQuestion());
            vo.setContent(c.getContent());
            vo.setEvidence(c.getEvidence());
            vo.setStage(c.getStage());
            vo.setAgeRange(c.getAgeRange());
            vo.setAgeMinMonths(c.getAgeMinMonths());
            vo.setAgeMaxMonths(c.getAgeMaxMonths());
            vo.setIntent(c.getIntent());
            vo.setRiskHint(c.getRiskHint());
            vo.setDiseaseTags(c.getDiseaseTags());
            vo.setSourceTitle(c.getSourceTitle());
            vo.setEnabled(c.getEnabled());
            vo.setVectorStatus(c.getVectorStatus());
            vo.setUpdateTime(c.getUpdateTime());
            voList.add(vo);
        }
        return PageResult.of(pn, ps, pageInfo.getTotal(), voList);
    }

    @Override
    public void toggleChunk(Long id) {
        KbChunk chunk = chunkMapper.selectById(id);
        if (chunk == null) {
            throw new RuntimeException("知识块不存在");
        }
        int newEnabled = chunk.getEnabled() != null && chunk.getEnabled() == 1 ? 0 : 1;
        KbChunk upd = new KbChunk();
        upd.setId(id);
        upd.setEnabled(newEnabled);
        upd.setUpdateTime(LocalDateTime.now());
        if (newEnabled == 1) {
            upd.setVectorStatus(2);
            chunkMapper.updateById(upd);
            syncChunks(List.of(id));
        } else {
            upd.setVectorStatus(0);
            chunkMapper.updateById(upd);
            deleteVector(id);
        }
    }

    @Override
    public void deleteDoc(Long id) {
        KbDocument doc = docMapper.selectById(id);
        if (doc == null) {
            throw new RuntimeException("文档不存在");
        }
        List<KbChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocId, id));
        for (KbChunk c : chunks) {
            deleteVector(c.getId());
        }
        chunkMapper.delete(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocId, id));
        docMapper.deleteById(id);
    }

    @Override
    public long countAll() {
        return chunkMapper.selectCount(null);
    }

    @Override
    public long countEnabled() {
        return chunkMapper.selectCount(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getEnabled, 1));
    }

    // ==========================================================
    // 内部
    // ==========================================================

    private KbDocument ensureDoc(String docCode, JsonNode row) {
        KbDocument doc = docMapper.selectOne(new LambdaQueryWrapper<KbDocument>()
                .eq(KbDocument::getDocCode, docCode).last("LIMIT 1"));
        String title = orDefault(text(row, "title"), docCode);
        if (doc == null) {
            doc = new KbDocument();
            doc.setDocCode(docCode);
            doc.setTitle(title);
            doc.setSourceOrg(text(row, "source_org"));
            doc.setSourceUrl(text(row, "source_url"));
            doc.setPublishDate(text(row, "publish_date"));
            doc.setVersion("v1");
            doc.setStatus(1);
            doc.setChunkCount(0);
            doc.setCreateTime(LocalDateTime.now());
            doc.setUpdateTime(LocalDateTime.now());
            docMapper.insert(doc);
            return doc;
        }
        boolean changed = !Objects.equals(doc.getTitle(), title)
                || !Objects.equals(doc.getSourceOrg(), text(row, "source_org"))
                || !Objects.equals(doc.getSourceUrl(), text(row, "source_url"))
                || !Objects.equals(doc.getPublishDate(), text(row, "publish_date"));
        if (changed) {
            doc.setTitle(title);
            doc.setSourceOrg(text(row, "source_org"));
            doc.setSourceUrl(text(row, "source_url"));
            doc.setPublishDate(text(row, "publish_date"));
            doc.setUpdateTime(LocalDateTime.now());
            docMapper.updateById(doc);
        }
        return doc;
    }

    private Long findFaqId(String question) {
        List<AiFaq> list = faqMapper.selectList(new LambdaQueryWrapper<AiFaq>()
                .eq(AiFaq::getQuestion, question).last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0).getId();
    }

    private static class SyncResult {
        int embedded;
        int failed;
    }

    /**
     * 把给定 chunk 的向量同步到 pgvector：每批 embed-batch-size 条，先删旧向量（按 chunkId 元数据）再添加
     */
    private SyncResult syncChunks(List<Long> chunkIds) {
        SyncResult result = new SyncResult();
        if (kbVectorStore == null || chunkIds == null || chunkIds.isEmpty()) {
            return result;
        }
        int batch = Math.max(1, aiProperties.getRag().getEmbedBatchSize());
        for (int from = 0; from < chunkIds.size(); from += batch) {
            List<Long> subIds = chunkIds.subList(from, Math.min(from + batch, chunkIds.size()));
            List<KbChunk> chunks = chunkMapper.selectBatchIds(subIds);
            List<KbChunk> usable = chunks.stream()
                    .filter(c -> c.getEnabled() != null && c.getEnabled() == 1)
                    .collect(Collectors.toList());
            if (usable.isEmpty()) {
                continue;
            }
            try {
                for (KbChunk c : usable) {
                    deleteVector(c.getId());
                }
                List<Document> docs = new ArrayList<>();
                for (KbChunk c : usable) {
                    docs.add(toDocument(c));
                }
                kbVectorStore.add(docs);
                for (KbChunk c : usable) {
                    KbChunk upd = new KbChunk();
                    upd.setId(c.getId());
                    upd.setVectorStatus(1);
                    upd.setUpdateTime(LocalDateTime.now());
                    chunkMapper.updateById(upd);
                }
                result.embedded += usable.size();
            } catch (Exception e) {
                result.failed += usable.size();
                log.warn("向量化批次失败（{} 条）：{}", usable.size(), e.getMessage());
            }
        }
        return result;
    }

    private Document toDocument(KbChunk c) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("kbCode", KB_CODE);
        meta.put("chunkId", String.valueOf(c.getId()));
        meta.put("qaCode", orDefault(c.getQaCode(), ""));
        meta.put("chunkType", orDefault(c.getChunkType(), "paragraph"));
        meta.put("question", orDefault(c.getQuestion(), ""));
        meta.put("evidence", orDefault(c.getEvidence(), ""));
        meta.put("sourceTitle", orDefault(c.getSourceTitle(), ""));
        meta.put("sourceUrl", orDefault(c.getSourceUrl(), ""));
        meta.put("stage", orDefault(c.getStage(), ""));
        meta.put("ageMinMonths", c.getAgeMinMonths() == null ? 0 : c.getAgeMinMonths());
        meta.put("ageMaxMonths", c.getAgeMaxMonths() == null ? 72 : c.getAgeMaxMonths());
        meta.put("intent", orDefault(c.getIntent(), ""));
        meta.put("riskHint", orDefault(c.getRiskHint(), ""));
        meta.put("diseaseTags", orDefault(c.getDiseaseTags(), ""));
        return Document.builder().text(c.getContent()).metadata(meta).build();
    }

    private void deleteVector(Long chunkId) {
        if (kbVectorStore == null || chunkId == null) {
            return;
        }
        try {
            kbVectorStore.delete(new FilterExpressionBuilder().eq("chunkId", String.valueOf(chunkId)).build());
        } catch (Exception e) {
            log.warn("删除旧向量失败 chunkId={}：{}", chunkId, e.getMessage());
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        String s = v.asText();
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String orDefault(String s, String def) {
        return s == null ? def : s;
    }
}
