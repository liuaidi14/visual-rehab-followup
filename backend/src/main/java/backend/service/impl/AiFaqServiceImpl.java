package backend.service.impl;

import backend.ai.TopicClassifier;
import backend.dto.AiFaqQueryRequest;
import backend.dto.AiFaqSaveRequest;
import backend.dto.AiFaqVO;
import backend.dto.PageResult;
import backend.entity.AiFaq;
import backend.mapper.AiFaqMapper;
import backend.service.AiFaqService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AI 知识库管理实现
 */
@Service
public class AiFaqServiceImpl implements AiFaqService {

    @Autowired
    private AiFaqMapper faqMapper;

    @Autowired
    private TopicClassifier topicClassifier;

    @Override
    public PageResult<AiFaqVO> page(AiFaqQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<AiFaq> wrapper = new LambdaQueryWrapper<>();
        if (request.getCategory() != null) {
            wrapper.eq(AiFaq::getCategory, request.getCategory());
        }
        if (request.getStatus() != null) {
            wrapper.eq(AiFaq::getStatus, request.getStatus());
        }
        if (request.getKeyword() != null && !request.getKeyword().isBlank()) {
            String kw = request.getKeyword().trim();
            wrapper.and(w -> w.like(AiFaq::getQuestion, kw)
                    .or().like(AiFaq::getKeywords, kw)
                    .or().like(AiFaq::getAnswer, kw));
        }
        wrapper.orderByDesc(AiFaq::getPriority).orderByDesc(AiFaq::getId);

        PageHelper.startPage(pageNum, pageSize);
        List<AiFaq> list = faqMapper.selectList(wrapper);
        PageInfo<AiFaq> pageInfo = new PageInfo<>(list);
        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(list));
    }

    @Override
    public AiFaqVO getDetail(Long id) {
        AiFaq faq = faqMapper.selectById(id);
        if (faq == null) {
            throw new RuntimeException("知识库条目不存在");
        }
        return toVOList(Collections.singletonList(faq)).get(0);
    }

    @Override
    public Long create(AiFaqSaveRequest request) {
        validate(request);
        AiFaq faq = new AiFaq();
        faq.setCategory(request.getCategory() == null ? TopicClassifier.TOPIC_AFFAIR : request.getCategory());
        faq.setQuestion(request.getQuestion().trim());
        faq.setKeywords(request.getKeywords());
        faq.setAnswer(request.getAnswer());
        faq.setPriority(request.getPriority() == null ? 0 : request.getPriority());
        faq.setHitCount(0);
        faq.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        faqMapper.insert(faq);
        return faq.getId();
    }

    @Override
    public void update(Long id, AiFaqSaveRequest request) {
        AiFaq exists = faqMapper.selectById(id);
        if (exists == null) {
            throw new RuntimeException("知识库条目不存在");
        }
        validate(request);
        AiFaq faq = new AiFaq();
        faq.setId(id);
        faq.setCategory(request.getCategory());
        faq.setQuestion(request.getQuestion().trim());
        faq.setKeywords(request.getKeywords());
        faq.setAnswer(request.getAnswer());
        faq.setPriority(request.getPriority());
        faq.setStatus(request.getStatus());
        faqMapper.updateById(faq);
    }

    @Override
    public void delete(Long id) {
        AiFaq exists = faqMapper.selectById(id);
        if (exists == null) {
            throw new RuntimeException("知识库条目不存在");
        }
        faqMapper.deleteById(id);
    }

    private void validate(AiFaqSaveRequest request) {
        if (request == null) {
            throw new RuntimeException("参数不能为空");
        }
        if (request.getQuestion() == null || request.getQuestion().isBlank()) {
            throw new RuntimeException("标准问题不能为空");
        }
        if (request.getAnswer() == null || request.getAnswer().isBlank()) {
            throw new RuntimeException("标准答案不能为空");
        }
        if (request.getCategory() != null
                && (request.getCategory() < 1 || request.getCategory() > 4)) {
            throw new RuntimeException("分类取值 1-训练方案 2-用眼生活 3-心理与家庭 4-事务办理");
        }
    }

    private List<AiFaqVO> toVOList(List<AiFaq> list) {
        List<AiFaqVO> voList = new ArrayList<>();
        if (list == null) {
            return voList;
        }
        for (AiFaq faq : list) {
            AiFaqVO vo = new AiFaqVO();
            vo.setId(faq.getId());
            vo.setCategory(faq.getCategory());
            vo.setCategoryName(topicClassifier.topicName(faq.getCategory()));
            vo.setQuestion(faq.getQuestion());
            vo.setKeywords(faq.getKeywords());
            vo.setAnswer(faq.getAnswer());
            vo.setPriority(faq.getPriority());
            vo.setHitCount(faq.getHitCount());
            vo.setStatus(faq.getStatus());
            vo.setUpdateTime(faq.getUpdateTime());
            voList.add(vo);
        }
        return voList;
    }
}
