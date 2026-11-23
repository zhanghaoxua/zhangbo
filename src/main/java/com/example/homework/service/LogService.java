package com.example.homework.service;

import com.example.homework.entity.OperationLog;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.User;
import com.example.homework.mapper.OperationLogMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

/** 操作日志服务：记录登录、增删改查、批改等关键行为 */
@Service
public class LogService {
    private final OperationLogMapper logMapper;

    public LogService(OperationLogMapper logMapper) {
        this.logMapper = logMapper;
    }

    public void record(String module, String operation, String detail) {
        User user = AuthContext.currentUserOrNull();
        OperationLog log = new OperationLog();
        if (user != null) {
            log.setUserId(user.getId());
            log.setUsername(user.getUsername());
        }
        log.setModule(module);
        log.setOperation(operation);
        log.setDetail(detail == null ? "" : detail.length() > 480 ? detail.substring(0, 480) : detail);
        log.setIp(clientIp());
        logMapper.insert(log);
    }

    public PageResult<OperationLog> page(String keyword, String startTime, String endTime, int pageNum, int pageSize) {
        int offset = (pageNum - 1) * pageSize;
        List<OperationLog> list = logMapper.selectList(keyword, startTime, endTime, offset, pageSize);
        Long total = logMapper.countList(keyword, startTime, endTime);
        return new PageResult<>(list, total, pageNum, pageSize);
    }

    public List<OperationLog> exportRows(String keyword, String startTime, String endTime) {
        return logMapper.selectList(keyword, startTime, endTime, 0, 100000);
    }

    private String clientIp() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return "-";
        }
        HttpServletRequest request = attrs.getRequest();
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        return ip == null ? "-" : ip.length() > 50 ? ip.substring(0, 50) : ip;
    }
}
