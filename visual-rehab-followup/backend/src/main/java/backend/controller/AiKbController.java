package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.KbChunkVO;
import backend.dto.KbImportRequest;
import backend.dto.PageResult;
import backend.dto.RagSearchHitVO;
import backend.dto.RagSearchRequest;
import backend.dto.RagSearchResultVO;
import backend.entity.AiAnswerFeedback;
import backend.entity.KbDocument;
import backend.entity.RagQueryLog;
import backend.mapper.AiAnswerFeedbackMapper;
import backend.mapper.RagQueryLogMapper;
import backend.rag.RagTrace;
import backend.rag.RetrievalResult;
import backend.rag.RetrievalService;
import backend.rag.RetrievedChunk;
import backend.service.KbService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * RAG 知识库管理 + 检索调试/评测 + 检索日志/知识盲区（仅管理员）
 */
@Tag(name = "RAG 知识库与检索运维")
@RestController
@RequestMapping("/ai/kb")
@RequireRole({4})
public class AiKbController {

    @Autowired
    private KbService kbService;

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private RagQueryLogMapper ragQueryLogMapper;

    @Autowired
    private AiAnswerFeedbackMapper feedbackMapper;

    @Operation(summary = "知识库文档列表")
    @GetMapping("/docs")
    public Result<List<KbDocument>> docs() {
        return Result.success(kbService.listDocs());
    }

    @Operation(summary = "知识块分页（含向量同步状态）")
    @GetMapping("/chunks")
    public Result<PageResult<KbChunkVO>> chunks(@RequestParam(required = false) Integer pageNum,
                                                @RequestParam(required = false) Integer pageSize,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String docCode,
                                                @RequestParam(required = false) Integer vectorStatus,
                                                @RequestParam(required = false) Integer enabled) {
        return Result.success(kbService.pageChunks(pageNum, pageSize, keyword, docCode, vectorStatus, enabled));
    }

    @Operation(summary = "导入 JSONL 知识块并同步向量")
    @PostMapping("/import")
    public Result<Map<String, Object>> importJsonl(@RequestBody KbImportRequest request) {
        return Result.success(kbService.importJsonl(request == null ? null : request.getJsonl()));
    }

    @Operation(summary = "重建向量索引（清空向量库后全量重嵌启用块）")
    @PostMapping("/reindex")
    public Result<Map<String, Object>> reindex() {
        return Result.success(kbService.reindexAll());
    }

    @Operation(summary = "启停单个知识块（同步增删向量）")
    @PutMapping("/chunk/{id}/toggle")
    public Result<String> toggle(@PathVariable Long id) {
        kbService.toggleChunk(id);
        return Result.success("已更新");
    }

    @Operation(summary = "删除文档（级联清 chunk 与向量）")
    @DeleteMapping("/doc/{id}")
    public Result<String> deleteDoc(@PathVariable Long id) {
        kbService.deleteDoc(id);
        return Result.success("已删除");
    }

    @Operation(summary = "检索调试/评测：支持 dense/lexical/hybrid/hybrid_rewrite/full 消融模式")
    @PostMapping("/search")
    public Result<RagSearchResultVO> search(@RequestBody RagSearchRequest request) {
        if (request == null || !StringUtils.hasText(request.getQuery())) {
            throw new RuntimeException("query 不能为空");
        }
        RetrievalResult res = retrievalService.retrieve(request);
        RagTrace trace = res.trace();
        RagSearchResultVO vo = new RagSearchResultVO();
        vo.setMode(trace.getMode());
        vo.setQuery(request.getQuery());
        vo.setHit(res.hit());
        vo.setRefuseReason(res.refuseReason());
        vo.setFinalTopScore(trace.getFinalTopScore());
        vo.setDenseTopScore(trace.getDenseTopScore());
        vo.setDegraded(trace.isDegraded());
        vo.setDegradeReasons(trace.getDegradeReasons());
        vo.setRewrittenQueries(trace.getRewrite().getQueries());
        vo.setRewriteTriggered(trace.getRewrite().isTriggered());
        vo.setRerankApplied(trace.getRerank().isApplied());
        vo.setRetrieveMs((int) trace.getRetrieveMs());
        vo.setRewriteMs((int) trace.getRewriteMs());
        vo.setRerankMs((int) trace.getRerankMs());
        List<RagSearchHitVO> hits = new ArrayList<>();
        for (RetrievedChunk c : res.chunks()) {
            RagSearchHitVO h = new RagSearchHitVO();
            h.setChunkId(c.getChunkId());
            h.setQaCode(c.getQaCode());
            h.setChunkType(c.getChunkType());
            h.setQuestion(c.getQuestion());
            h.setContent(c.getContent());
            h.setEvidence(c.getEvidence());
            h.setSourceTitle(c.getSourceTitle());
            h.setStage(c.getStage());
            h.setIntent(c.getIntent());
            h.setScore(c.getScore());
            h.setDenseScore(c.getDenseScore());
            h.setLexicalScore(c.getLexicalScore());
            h.setRerankScore(c.getRerankScore());
            h.setOrigin(c.getOrigin());
            h.setDenseRank(c.getDenseRank());
            h.setLexicalRank(c.getLexicalRank());
            h.setRewriteRank(c.getRewriteRank());
            h.setRerankRank(c.getRerankRank());
            hits.add(h);
        }
        vo.setChunks(hits);
        return Result.success(vo);
    }

    @Operation(summary = "检索日志分页")
    @GetMapping("/logs")
    public Result<PageResult<RagQueryLog>> logs(@RequestParam(required = false) Integer pageNum,
                                                @RequestParam(required = false) Integer pageSize,
                                                @RequestParam(required = false) Integer hit) {
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 100);
        LambdaQueryWrapper<RagQueryLog> wrapper = new LambdaQueryWrapper<>();
        if (hit != null) {
            wrapper.eq(RagQueryLog::getHit, hit);
        }
        wrapper.orderByDesc(RagQueryLog::getId);
        PageHelper.startPage(pn, ps);
        List<RagQueryLog> list = ragQueryLogMapper.selectList(wrapper);
        PageInfo<RagQueryLog> pageInfo = new PageInfo<>(list);
        return Result.success(PageResult.of(pn, ps, pageInfo.getTotal(), list));
    }

    @Operation(summary = "知识盲区与反馈汇总：高频拒答问题、负反馈、命中率")
    @GetMapping("/gaps")
    public Result<Map<String, Object>> gaps(@RequestParam(required = false) Integer topN) {
        int n = topN == null || topN < 1 ? 15 : Math.min(topN, 50);
        List<RagQueryLog> recent = ragQueryLogMapper.selectList(new LambdaQueryWrapper<RagQueryLog>()
                .orderByDesc(RagQueryLog::getId).last("LIMIT 2000"));

        long total = recent.size();
        long hitCount = recent.stream().filter(l -> l.getHit() != null && l.getHit() == 1).count();
        long refuseCount = total - hitCount;

        // 高频拒答问题聚合
        Map<String, List<RagQueryLog>> refused = recent.stream()
                .filter(l -> l.getHit() == null || l.getHit() == 0)
                .collect(Collectors.groupingBy(l -> l.getQueryText() == null ? "" : l.getQueryText().trim(),
                        LinkedHashMap::new, Collectors.toList()));
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM-dd HH:mm");
        List<Map<String, Object>> gapList = refused.entrySet().stream()
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("query", e.getKey());
                    m.put("count", e.getValue().size());
                    m.put("reason", e.getValue().get(0).getRefuseReason());
                    RagQueryLog last = e.getValue().get(0);
                    m.put("lastTime", last.getCreateTime() == null ? "" : last.getCreateTime().format(fmt));
                    m.put("topScore", last.getFinalTopScore());
                    return m;
                })
                .sorted(Comparator.comparingInt((Map<String, Object> m) -> (Integer) m.get("count")).reversed())
                .limit(n)
                .collect(Collectors.toList());

        // 负反馈列表
        List<AiAnswerFeedback> negative = feedbackMapper.selectList(new LambdaQueryWrapper<AiAnswerFeedback>()
                .eq(AiAnswerFeedback::getRating, -1)
                .orderByDesc(AiAnswerFeedback::getId)
                .last("LIMIT 20"));
        long feedbackTotal = feedbackMapper.selectCount(null);
        long feedbackGood = feedbackMapper.selectCount(new LambdaQueryWrapper<AiAnswerFeedback>()
                .eq(AiAnswerFeedback::getRating, 1));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("windowLogs", total);
        out.put("hitCount", hitCount);
        out.put("refuseCount", refuseCount);
        out.put("hitRate", total == 0 ? 0 : Math.round(hitCount * 1000.0 / total) / 1000.0);
        out.put("feedbackTotal", feedbackTotal);
        out.put("feedbackGood", feedbackGood);
        out.put("gaps", gapList);
        out.put("negativeFeedback", negative);
        return Result.success(out);
    }
}
