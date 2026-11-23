package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.entity.User;
import com.example.homework.service.LogService;
import com.example.homework.service.UserService;
import com.example.homework.util.AuthContext;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpSession;
import java.util.Map;

/** 登录、注册、退出 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService userService;
    private final LogService logService;

    public AuthController(UserService userService, LogService logService) {
        this.userService = userService;
        this.logService = logService;
    }

    @PostMapping("/login")
    public Result<User> login(@RequestBody Map<String, String> body, HttpSession session) {
        User user = userService.login(body.get("username"), body.get("password"));
        session.setAttribute(AuthContext.SESSION_USER, user);
        logService.record("登录", "登录", "用户登录：" + user.getUsername());
        return Result.ok(withoutPassword(user));
    }

    @PostMapping("/register")
    public Result<Void> register(@RequestBody Map<String, String> body) {
        userService.register(body.get("username"), body.get("password"), body.get("realName"),
                body.get("role"), body.get("studentNo"), body.get("className"),
                body.get("email"), body.get("phone"));
        return Result.ok();
    }

    @GetMapping("/current")
    public Result<User> current() {
        return Result.ok(withoutPassword(AuthContext.currentUser()));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpSession session) {
        User user = AuthContext.currentUser();
        logService.record("登录", "登出", "用户退出：" + user.getUsername());
        session.invalidate();
        return Result.ok();
    }

    private User withoutPassword(User user) {
        user.setPassword(null);
        return user;
    }
}
