package backend.service.impl;

import backend.dto.LoginRequest;
import backend.dto.LoginResponse;
import backend.dto.UserInfoResponse;
import backend.dto.UserRegisterRequest;
import backend.entity.User;
import backend.mapper.UserMapper;
import backend.service.UserService;
import backend.utils.JwtUtil;
import backend.utils.MaskUtil;
import backend.utils.PasswordUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    @Autowired
    private JwtUtil jwtUtil;

    @Override
    public void register(UserRegisterRequest request) {
        if (request == null || request.getUsername() == null || request.getPassword() == null) {
            throw new RuntimeException("用户名和密码不能为空");
        }
        if (!request.getPassword().equals(request.getCheckPassword())) {
            throw new RuntimeException("两次密码不一致");
        }
        // 用户名或手机号查重
        long count = count(new LambdaQueryWrapper<User>()
                .and(wrapper -> wrapper
                        .eq(User::getUsername, request.getUsername())
                        .or()
                        .eq(request.getPhone() != null, User::getPhone, request.getPhone())));
        if (count > 0) {
            throw new RuntimeException("用户名或手机号已存在");
        }

        User user = new User();
        user.setUsername(request.getUsername());
        user.setPassword(PasswordUtil.encode(request.getPassword()));
        user.setPhone(request.getPhone());
        user.setRole(2); // 默认随访顾问，管理员由后台指定
        user.setAccountStatus(1);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        save(user);
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        if (request == null || request.getUsername() == null || request.getPassword() == null) {
            throw new RuntimeException("用户名和密码不能为空");
        }
        User user = getOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, request.getUsername())
                .or()
                .eq(User::getPhone, request.getUsername())
                .last("limit 1"));
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }
        if (!PasswordUtil.matches(request.getPassword(), user.getPassword())) {
            throw new RuntimeException("密码错误");
        }
        if (user.getAccountStatus() == null || user.getAccountStatus() == 0) {
            throw new RuntimeException("账号已被禁用，请联系管理员");
        }
        if (user.getAccountStatus() == 2) {
            throw new RuntimeException("账号已离职，禁止登录");
        }

        // 更新最后登录时间
        user.setLastLoginTime(LocalDateTime.now());
        updateById(user);

        String token = jwtUtil.generateToken(user.getId(), user.getRole());

        LoginResponse response = new LoginResponse();
        response.setToken(token);
        response.setUserId(user.getId());
        response.setUsername(user.getUsername());
        response.setRealName(user.getRealName());
        response.setPhone(user.getPhone());
        response.setRole(user.getRole());
        response.setRegionCode(user.getRegionCode());
        response.setHospitalId(user.getHospitalId());
        response.setDepartmentId(user.getDepartmentId());
        return response;
    }

    @Override
    public UserInfoResponse getCurrentUserInfo(Long userId) {
        User user = getById(userId);
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }
        UserInfoResponse response = new UserInfoResponse();
        response.setUserId(user.getId());
        response.setUsername(user.getUsername());
        response.setRealName(user.getRealName());
        response.setPhone(MaskUtil.maskPhone(user.getPhone()));
        response.setAvatarUrl(user.getAvatarUrl());
        response.setGender(user.getGender());
        response.setRole(user.getRole());
        response.setRegionCode(user.getRegionCode());
        response.setHospitalId(user.getHospitalId());
        response.setDepartmentId(user.getDepartmentId());
        response.setTeamId(user.getTeamId());
        response.setEmployeeNo(user.getEmployeeNo());
        response.setAccountStatus(user.getAccountStatus());
        return response;
    }
}
