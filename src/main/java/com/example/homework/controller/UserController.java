package com.example.homework.controller;

import com.example.homework.entity.PageResult;
import com.example.homework.entity.Result;
import com.example.homework.entity.User;
import com.example.homework.service.UserService;
import com.example.homework.util.AuthContext;
import com.example.homework.util.CsvUtil;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.util.*;

/** 用户管理、个人中心与数据导入导出 */
@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public Result<PageResult<User>> page(@RequestParam(defaultValue = "1") int pageNum,
                                         @RequestParam(defaultValue = "10") int pageSize,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) String role) {
        AuthContext.requireRole("ADMIN");
        PageResult<User> page = userService.page(keyword, role, pageNum, pageSize);
        page.getList().forEach(u -> u.setPassword(null));
        return Result.ok(page);
    }

    @PostMapping
    public Result<User> create(@RequestBody User user) {
        AuthContext.requireRole("ADMIN");
        return Result.ok(userService.create(user, user.getPassword()));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @RequestBody User user) {
        AuthContext.requireRole("ADMIN");
        user.setId(id);
        userService.update(user);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        AuthContext.requireRole("ADMIN");
        userService.delete(id);
        return Result.ok();
    }

    @PutMapping("/{id}/status")
    public Result<Void> status(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        AuthContext.requireRole("ADMIN");
        userService.updateStatus(id, body.get("status"));
        return Result.ok();
    }

    @GetMapping("/teachers")
    public Result<List<User>> teachers() {
        List<User> users = userService.teachers();
        users.forEach(u -> u.setPassword(null));
        return Result.ok(users);
    }

    @PutMapping("/profile")
    public Result<Void> profile(@RequestBody User user) {
        userService.updateProfile(user);
        return Result.ok();
    }

    @PutMapping("/password")
    public Result<Void> password(@RequestBody Map<String, String> body) {
        userService.changePassword(body.get("oldPassword"), body.get("newPassword"));
        return Result.ok();
    }

    @GetMapping("/export.csv")
    public void exportCsv(@RequestParam(required = false) String keyword,
                          @RequestParam(required = false) String role,
                          HttpServletResponse response) throws Exception {
        AuthContext.requireRole("ADMIN");
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode("用户数据.csv", "UTF-8"));
        List<List<Object>> rows = new ArrayList<>();
        for (User u : userService.exportRows(keyword, role)) {
            rows.add(Arrays.asList(u.getId(), u.getUsername(), u.getRealName(), u.getRole(),
                    u.getStudentNo(), u.getClassName(), u.getEmail(), u.getPhone(), u.getStatus()));
        }
        CsvUtil.write(response.getOutputStream(),
                Arrays.asList("ID", "账号", "姓名", "角色", "学号", "班级", "邮箱", "手机号", "状态"), rows);
    }

    @PostMapping("/import.csv")
    public Result<Integer> importCsv(@RequestParam("file") MultipartFile file) {
        AuthContext.requireRole("ADMIN");
        return Result.ok(userService.importStudents(file));
    }
}
