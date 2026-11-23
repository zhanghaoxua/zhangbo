package com.example.homework.util;

import com.example.homework.entity.User;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpSession;

/** 从当前会话中获取登录用户，供 Controller/Service 做权限判断 */
public final class AuthContext {

    public static final String SESSION_USER = "currentUser";

    private AuthContext() { }

    public static User currentUser() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            throw new IllegalStateException("未登录或会话已失效");
        }
        HttpSession session = attrs.getRequest().getSession(false);
        Object obj = session == null ? null : session.getAttribute(SESSION_USER);
        if (!(obj instanceof User)) {
            throw new IllegalStateException("未登录或会话已失效");
        }
        return (User) obj;
    }

    public static User currentUserOrNull() {
        try {
            return currentUser();
        } catch (Exception e) {
            return null;
        }
    }

    /** 校验当前用户角色，不满足则抛出异常 */
    public static User requireRole(String... roles) {
        User user = currentUser();
        for (String role : roles) {
            if (role.equals(user.getRole())) {
                return user;
            }
        }
        throw new IllegalStateException("当前角色无权执行此操作");
    }

    public static boolean isAdmin() {
        User u = currentUserOrNull();
        return u != null && "ADMIN".equals(u.getRole());
    }

    public static boolean isTeacher() {
        User u = currentUserOrNull();
        return u != null && "TEACHER".equals(u.getRole());
    }
}
