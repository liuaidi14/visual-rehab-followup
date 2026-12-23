package backend.service;

import backend.dto.BlacklistQueryRequest;
import backend.dto.BlacklistSaveRequest;
import backend.dto.BlacklistVO;
import backend.dto.PageResult;
import backend.entity.Blacklist;
import com.baomidou.mybatisplus.extension.service.IService;

public interface BlacklistService extends IService<Blacklist> {

    PageResult<BlacklistVO> pageQuery(BlacklistQueryRequest request);

    Long create(BlacklistSaveRequest request);

    /** 解除黑名单 */
    void release(Long id);

    void delete(Long id);

    /**
     * 是否命中黑名单（手机号 / 身份证）
     * @return 命中的原因，未命中返回 null
     */
    String matchBlacklist(String phone, String idCardNo);
}
