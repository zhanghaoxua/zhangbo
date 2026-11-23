package com.example.homework.interceptor;

import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/** 会话与角色访问拦截：API 未登录返回 401，页面未登录跳转登录页 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String uri = request.getRequestURI();
        if ("/api/auth/login".equals(uri) || "/api/auth/register".equals(uri)) {
            return true;
        }
        Object user = request.getSession(false) == null ? null
                : request.getSession(false).getAttribute(AuthContext.SESSION_USER);
        if (user != null) {
            return true;
        }
        if (uri.startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":401,\"message\":\"未登录或会话已失效\",\"data\":null}");
        } else {
            response.sendRedirect(request.getContextPath() + "/login.html");
        }
        return false;
    }
}
