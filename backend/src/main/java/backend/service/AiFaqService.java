package backend.service;

import backend.dto.AiFaqQueryRequest;
import backend.dto.AiFaqSaveRequest;
import backend.dto.AiFaqVO;
import backend.dto.PageResult;

/**
 * AI 知识库管理（后台运营维护标准问答）
 */
public interface AiFaqService {

    PageResult<AiFaqVO> page(AiFaqQueryRequest request);

    AiFaqVO getDetail(Long id);

    Long create(AiFaqSaveRequest request);

    void update(Long id, AiFaqSaveRequest request);

    void delete(Long id);
}
