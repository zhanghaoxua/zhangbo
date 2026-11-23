package com.example.homework.controller;

import com.example.homework.entity.OperationLog;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.Result;
import com.example.homework.service.LogService;
import com.example.homework.util.AuthContext;
import com.example.homework.util.CsvUtil;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 操作日志查询与下载（仅管理员） */
@RestController
@RequestMapping("/api/logs")
public class LogController {
    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    @GetMapping
    public Result<PageResult<OperationLog>> page(@RequestParam(defaultValue = "1") int pageNum,
                                                 @RequestParam(defaultValue = "10") int pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String startTime,
                                                 @RequestParam(required = false) String endTime) {
        AuthContext.requireRole("ADMIN");
        return Result.ok(logService.page(keyword, startTime, endTime, pageNum, pageSize));
    }

    @GetMapping("/export.csv")
    public void exportCsv(@RequestParam(required = false) String keyword,
                          @RequestParam(required = false) String startTime,
                          @RequestParam(required = false) String endTime,
                          HttpServletResponse response) throws Exception {
        AuthContext.requireRole("ADMIN");
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode("操作日志.csv", "UTF-8"));
        List<List<Object>> rows = new ArrayList<>();
        for (OperationLog log : logService.exportRows(keyword, startTime, endTime)) {
            rows.add(Arrays.asList(log.getId(), log.getUsername(), log.getModule(), log.getOperation(),
                    log.getDetail(), log.getIp(), log.getCreateTime()));
        }
        CsvUtil.write(response.getOutputStream(),
                Arrays.asList("ID", "操作人", "模块", "操作", "详情", "IP", "时间"), rows);
    }
}
