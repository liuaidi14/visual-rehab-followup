package backend.service;

import backend.dto.LoginRequest;
import backend.dto.LoginResponse;
import backend.dto.UserInfoResponse;
import backend.dto.UserRegisterRequest;
import backend.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;

public interface UserService extends IService<User> {
    void register(UserRegisterRequest request);

    LoginResponse login(LoginRequest request);

    UserInfoResponse getCurrentUserInfo(Long userId);
}
