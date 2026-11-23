package com.example.homework.controller;

import com.example.homework.entity.Submission;
import com.example.homework.service.SubmissionService;
import com.example.homework.util.FileStorageUtil;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.file.Path;

/** 附件下载：按角色校验权限后流式返回文件 */
@RestController
@RequestMapping("/api/files")
public class FileController {
    private final SubmissionService submissionService;
    private final FileStorageUtil fileStorage;

    public FileController(SubmissionService submissionService, FileStorageUtil fileStorage) {
        this.submissionService = submissionService;
        this.fileStorage = fileStorage;
    }

    @GetMapping("/download/{submissionId}")
    public ResponseEntity<Resource> download(@PathVariable Long submissionId) throws Exception {
        Submission submission = submissionService.getById(submissionId);
        Path path = fileStorage.resolve(submission.getFilePath());
        Resource resource = new UrlResource(path.toUri());
        String name = submission.getFileName() == null ? "attachment" : submission.getFileName();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''"
                        + URLEncoder.encode(name, "UTF-8"))
                .body(resource);
    }
}
