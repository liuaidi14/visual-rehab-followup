package backend.service.impl;

import backend.common.UserContext;
import backend.dto.BlacklistQueryRequest;
import backend.dto.BlacklistSaveRequest;
import backend.dto.BlacklistVO;
import backend.dto.PageResult;
import backend.entity.Blacklist;
import backend.entity.User;
import backend.mapper.BlacklistMapper;
import backend.mapper.UserMapper;
import backend.service.BlacklistService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class BlacklistServiceImpl extends ServiceImpl<BlacklistMapper, Blacklist> implements BlacklistService {

    /** 类型常量 */
    private static final int TYPE_PHONE = 1;
    private static final int TYPE_ID_CARD = 2;

    @Autowired
    private UserMapper userMapper;

    @Override
    public PageResult<BlacklistVO> pageQuery(BlacklistQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<Blacklist> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(request.getKeyword())) {
            wrapper.like(Blacklist::getTargetValue, request.getKeyword().trim());
        }
        if (request.getTargetType() != null) {
            wrapper.eq(Blacklist::getTargetType, request.getTargetType());
        }
        if (request.getStatus() != null) {
            wrapper.eq(Blacklist::getStatus, request.getStatus());
        }
        if (request.getStartDate() != null) {
            wrapper.ge(Blacklist::getCreateTime, request.getStartDate().atStartOfDay());
        }
        if (request.getEndDate() != null) {
            wrapper.lt(Blacklist::getCreateTime, request.getEndDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc(Blacklist::getCreateTime);

        PageHelper.startPage(pageNum, pageSize);
        List<Blacklist> list = list(wrapper);
        PageInfo<Blacklist> pageInfo = new PageInfo<>(list);

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(list));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(BlacklistSaveRequest request) {
        if (request.getTargetType() == null) {
            throw new RuntimeException("请选择黑名单类型");
        }
        if (!StringUtils.hasText(request.getTargetValue())) {
            throw new RuntimeException("黑名单值不能为空");
        }
        String value = request.getTargetValue().trim();
        long exists = count(new LambdaQueryWrapper<Blacklist>()
                .eq(Blacklist::getTargetType, request.getTargetType())
                .eq(Blacklist::getTargetValue, value)
                .eq(Blacklist::getStatus, 1));
        if (exists > 0) {
            throw new RuntimeException("该记录已在黑名单中");
        }

        Blacklist entity = new Blacklist();
        entity.setTargetType(request.getTargetType());
        entity.setTargetValue(value);
        entity.setReason(request.getReason());
        entity.setOperatorId(UserContext.getUserId());
        entity.setStatus(1);
        entity.setCreateTime(LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        save(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void release(Long id) {
        Blacklist entity = getById(id);
        if (entity == null) {
            throw new RuntimeException("黑名单记录不存在");
        }
        if (entity.getStatus() != null && entity.getStatus() == 0) {
            throw new RuntimeException("该记录已解除");
        }
        entity.setStatus(0);
        entity.setUpdateTime(LocalDateTime.now());
        updateById(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Blacklist entity = getById(id);
        if (entity == null) {
            throw new RuntimeException("黑名单记录不存在");
        }
        removeById(id);
    }

    @Override
    public String matchBlacklist(String phone, String idCardNo) {
        if (StringUtils.hasText(phone)) {
            Blacklist hit = getOne(new LambdaQueryWrapper<Blacklist>()
                    .eq(Blacklist::getTargetType, TYPE_PHONE)
                    .eq(Blacklist::getTargetValue, phone.trim())
                    .eq(Blacklist::getStatus, 1)
                    .last("limit 1"));
            if (hit != null) {
                return StringUtils.hasText(hit.getReason()) ? hit.getReason() : "手机号命中飞单黑名单";
            }
        }
        if (StringUtils.hasText(idCardNo)) {
            Blacklist hit = getOne(new LambdaQueryWrapper<Blacklist>()
                    .eq(Blacklist::getTargetType, TYPE_ID_CARD)
                    .eq(Blacklist::getTargetValue, idCardNo.trim())
                    .eq(Blacklist::getStatus, 1)
                    .last("limit 1"));
            if (hit != null) {
                return StringUtils.hasText(hit.getReason()) ? hit.getReason() : "身份证命中飞单黑名单";
            }
        }
        return null;
    }

    // ==================== 私有方法 ====================

    private List<BlacklistVO> toVOList(List<Blacklist> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> operatorIds = list.stream().map(Blacklist::getOperatorId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> nameMap = operatorIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(operatorIds).stream()
                        .filter(u -> u.getRealName() != null)
                        .collect(Collectors.toMap(User::getId, User::getRealName, (a, b) -> a));

        return list.stream().map(b -> {
            BlacklistVO vo = new BlacklistVO();
            vo.setId(b.getId());
            vo.setTargetType(b.getTargetType());
            vo.setTargetValue(b.getTargetValue());
            vo.setReason(b.getReason());
            vo.setOperatorId(b.getOperatorId());
            vo.setOperatorName(nameMap.get(b.getOperatorId()));
            vo.setStatus(b.getStatus());
            vo.setCreateTime(b.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }
}
