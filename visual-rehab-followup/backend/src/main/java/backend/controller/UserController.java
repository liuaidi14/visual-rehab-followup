package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.common.UserContext;
import backend.dto.LoginRequest;
import backend.dto.LoginResponse;
import backend.dto.UserInfoResponse;
import backend.dto.UserRegisterRequest;
import backend.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/user")
public class UserController {

    @Autowired
    private UserService userService;

    @PostMapping("/login")
    public Result<LoginResponse> login(@RequestBody LoginRequest request){
        log.info("用户登录: {}", request.getUsername());
        return Result.success(userService.login(request));
    }

    /**
     * 员工自助注册口子：只允许管理员调用。
     * 曾经是对所有已登录用户开放，患者/顾问的 token 也能造出一个正常状态的顾问账号，属于越权。
     * 正式建档请走「系统管理 → 账号管理」，那里才会校验区域/医院归属。
     */
    @RequireRole({4})
    @PostMapping("/register")
    public Result<String> register(@RequestBody UserRegisterRequest request){
        log.info("用户注册: {}", request.getUsername());
        userService.register(request);
        return Result.success("注册成功");
    }

    @GetMapping("/info")
    public Result<UserInfoResponse> info(){
        Long userId = UserContext.getUserId();
        return Result.success(userService.getCurrentUserInfo(userId));
    }
}
