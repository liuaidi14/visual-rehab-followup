package backend.service;

import backend.dto.AdminUserQueryRequest;
import backend.dto.AdminUserSaveRequest;
import backend.dto.AdminUserVO;
import backend.dto.PageResult;
import backend.dto.ResignRequest;
import backend.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;

public interface UserAdminService extends IService<User> {

    PageResult<AdminUserVO> pageQuery(AdminUserQueryRequest request);

    AdminUserVO detail(Long id);

    Long create(AdminUserSaveRequest request);

    void update(Long id, AdminUserSaveRequest request);

    /** 启用/禁用/离职状态切换 */
    void updateStatus(Long id, Integer accountStatus);

    void resetPassword(Long id, String newPassword);

    /**
     * 离职处理：锁定账号 + 名下患者批量转移
     * @return 转移的患者数量
     */
    int resign(Long id, ResignRequest request);
}
