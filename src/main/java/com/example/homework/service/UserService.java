package com.example.homework.service;

import com.example.homework.entity.PageResult;
import com.example.homework.entity.User;
import com.example.homework.mapper.UserMapper;
import com.example.homework.util.AuthContext;
import com.example.homework.util.PasswordUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** 用户与权限服务 */
@Service
public class UserService {
    private final UserMapper userMapper;
    private final LogService logService;
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,30}$");
    private static final Pattern EMAIL = Pattern.compile("^[\\w.-]+@[\\w.-]+\\.[A-Za-z]{2,}$");
    private static final List<String> VALID_ROLES = Arrays.asList("ADMIN", "TEACHER", "STUDENT");

    public UserService(UserMapper userMapper, LogService logService) {
        this.userMapper = userMapper;
        this.logService = logService;
    }

    public User login(String username, String password) {
        if (username == null || password == null || username.trim().isEmpty()) {
            throw new IllegalStateException("请输入账号和密码");
        }
        User user = userMapper.selectByUsername(username.trim());
        if (user == null) {
            throw new IllegalStateException("账号或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new IllegalStateException("该账号已被禁用，请联系管理员");
        }
        if (!PasswordUtil.matches(password, user.getPassword())) {
            throw new IllegalStateException("账号或密码错误");
        }
        userMapper.updateLastLogin(user.getId());
        return userMapper.selectById(user.getId());
    }

    @Transactional
    public User register(String username, String password, String realName, String role,
                         String studentNo, String className, String email, String phone) {
        validateAccount(username, password, realName, role, email);
        if (!"STUDENT".equals(role) && !"TEACHER".equals(role)) {
            throw new IllegalStateException("注册角色只能是学生或教师");
        }
        if (userMapper.selectByUsername(username.trim()) != null) {
            throw new IllegalStateException("该账号已被注册");
        }
        User user = new User();
        applyInput(user, username, realName, role, studentNo, className, email, phone);
        user.setPassword(PasswordUtil.encrypt(password));
        user.setStatus(1);
        userMapper.insert(user);
        logService.record("用户", "注册", "新用户注册：" + username + "（" + role + "）");
        return user;
    }

    public PageResult<User> page(String keyword, String role, int pageNum, int pageSize) {
        return new PageResult<>(userMapper.selectList(keyword, role, (pageNum - 1) * pageSize, pageSize),
                userMapper.countList(keyword, role), pageNum, pageSize);
    }

    public User getById(Long id) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new IllegalStateException("用户不存在");
        }
        return user;
    }

    public List<User> teachers() {
        return userMapper.selectByRole("TEACHER");
    }

    @Transactional
    public User create(User user, String password) {
        validateAccount(user.getUsername(), password, user.getRealName(), user.getRole(), user.getEmail());
        if (userMapper.selectByUsername(user.getUsername().trim()) != null) {
            throw new IllegalStateException("该账号已存在");
        }
        applyInput(user, user.getUsername(), user.getRealName(), user.getRole(), user.getStudentNo(),
                user.getClassName(), user.getEmail(), user.getPhone());
        user.setPassword(PasswordUtil.encrypt(password == null || password.isEmpty() ? "123456" : password));
        if (user.getStatus() == null) {
            user.setStatus(1);
        }
        userMapper.insert(user);
        logService.record("用户", "新增", "新增用户：" + user.getUsername());
        return user;
    }

    @Transactional
    public void update(User input) {
        User existing = getById(input.getId());
        validateAccount(existing.getUsername(), null, input.getRealName(), input.getRole(), input.getEmail());
        applyInput(existing, existing.getUsername(), input.getRealName(), input.getRole(), input.getStudentNo(),
                input.getClassName(), input.getEmail(), input.getPhone());
        existing.setStatus(input.getStatus() == null ? 1 : input.getStatus());
        userMapper.update(existing);
        logService.record("用户", "修改", "修改用户：" + existing.getUsername());
    }

    @Transactional
    public void updateStatus(Long id, Integer status) {
        User user = getById(id);
        if ("ADMIN".equals(user.getRole()) && (status == null || status != 1)) {
            throw new IllegalStateException("不能禁用管理员账号");
        }
        if (AuthContext.currentUser().getId().equals(id)) {
            throw new IllegalStateException("不能禁用当前登录账号");
        }
        userMapper.updateStatus(id, status);
        logService.record("用户", "修改", (status == 1 ? "启用" : "禁用") + "用户：" + user.getUsername());
    }

    @Transactional
    public void delete(Long id) {
        User user = getById(id);
        if (AuthContext.currentUser().getId().equals(id)) {
            throw new IllegalStateException("不能删除当前登录账号");
        }
        if ("ADMIN".equals(user.getRole())) {
            throw new IllegalStateException("不能删除管理员账号");
        }
        userMapper.deleteById(id);
        logService.record("用户", "删除", "删除用户：" + user.getUsername());
    }

    @Transactional
    public void updateProfile(User input) {
        User user = AuthContext.currentUser();
        if (input.getRealName() == null || input.getRealName().trim().isEmpty()) {
            throw new IllegalStateException("姓名不能为空");
        }
        if (input.getEmail() != null && !input.getEmail().trim().isEmpty() && !EMAIL.matcher(input.getEmail()).matches()) {
            throw new IllegalStateException("邮箱格式不正确");
        }
        User updated = new User();
        updated.setId(user.getId());
        updated.setRealName(input.getRealName().trim());
        updated.setStudentNo(input.getStudentNo());
        updated.setClassName(input.getClassName());
        updated.setEmail(input.getEmail());
        updated.setPhone(input.getPhone());
        userMapper.updateProfile(updated);
        logService.record("用户", "修改", "修改个人资料：" + user.getUsername());
    }

    @Transactional
    public void changePassword(String oldPassword, String newPassword) {
        User user = AuthContext.currentUser();
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalStateException("新密码至少 6 位");
        }
        if (!PasswordUtil.matches(oldPassword == null ? "" : oldPassword, user.getPassword())) {
            throw new IllegalStateException("原密码不正确");
        }
        userMapper.updatePassword(user.getId(), PasswordUtil.encrypt(newPassword));
        logService.record("用户", "修改", "修改密码：" + user.getUsername());
    }

    /** 批量导入学生：CSV 列依次为 账号,密码,姓名,学号,班级,邮箱,手机号 */
    @Transactional
    public int importStudents(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalStateException("请选择 CSV 文件");
        }
        int success = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (first && line.startsWith("账号")) {
                    first = false;
                    continue;
                }
                first = false;
                String[] cols = line.split(",", -1);
                if (cols.length < 5 || userMapper.selectByUsername(cols[0].trim()) != null) {
                    continue;
                }
                User user = new User();
                user.setUsername(cols[0].trim());
                user.setRealName(cols[2].trim());
                user.setRole("STUDENT");
                user.setStudentNo(cols[3].trim());
                user.setClassName(cols[4].trim());
                user.setEmail(cols.length > 5 ? cols[5].trim() : null);
                user.setPhone(cols.length > 6 ? cols[6].trim() : null);
                create(user, cols.length > 1 && !cols[1].trim().isEmpty() ? cols[1].trim() : "123456");
                success++;
            }
        } catch (Exception e) {
            if (e instanceof IllegalStateException) {
                throw (IllegalStateException) e;
            }
            throw new IllegalStateException("CSV 解析失败：" + e.getMessage(), e);
        }
        logService.record("用户", "导入", "批量导入学生 " + success + " 人");
        return success;
    }

    public List<User> exportRows(String keyword, String role) {
        return userMapper.selectList(keyword, role, 0, 100000);
    }

    private void validateAccount(String username, String password, String realName, String role, String email) {
        if (username == null || !USERNAME.matcher(username.trim()).matches()) {
            throw new IllegalStateException("账号需为 3-30 位字母、数字或下划线");
        }
        if (password != null && password.length() < 6) {
            throw new IllegalStateException("密码至少 6 位");
        }
        if (realName == null || realName.trim().isEmpty()) {
            throw new IllegalStateException("姓名不能为空");
        }
        if (role == null || !VALID_ROLES.contains(role)) {
            throw new IllegalStateException("角色不合法");
        }
        if (email != null && !email.trim().isEmpty() && !EMAIL.matcher(email.trim()).matches()) {
            throw new IllegalStateException("邮箱格式不正确");
        }
    }

    private void applyInput(User user, String username, String realName, String role,
                            String studentNo, String className, String email, String phone) {
        user.setUsername(username.trim());
        user.setRealName(realName.trim());
        user.setRole(role);
        user.setStudentNo(studentNo == null ? null : studentNo.trim());
        user.setClassName(className == null ? null : className.trim());
        user.setEmail(email == null ? null : email.trim());
        user.setPhone(phone == null ? null : phone.trim());
    }
}
