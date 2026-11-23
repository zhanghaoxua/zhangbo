package com.example.homework.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** 本地文件存储：路径相对于项目运行目录，便于整体迁移 */
@Component
public class FileStorageUtil {

    private static final Set<String> ALLOWED_EXT = new HashSet<>(Arrays.asList(
            "zip", "rar", "7z", "pdf", "doc", "docx", "txt", "java", "sql", "md", "png", "jpg", "jpeg", "xls", "xlsx"));

    @Value("${app.upload-dir:./data/uploads}")
    private String uploadDir;

    @Value("${app.max-upload-mb:20}")
    private long maxUploadMb;

    /** 保存附件，返回相对存储路径（如 2026-11-23/uuid.zip） */
    public String save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > maxUploadMb * 1024 * 1024) {
            throw new IllegalStateException("文件大小不能超过 " + maxUploadMb + "MB");
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!ALLOWED_EXT.contains(ext)) {
            throw new IllegalStateException("不支持的文件类型：." + ext);
        }
        try {
            String date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
            Path dir = Paths.get(uploadDir, date).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            String storedName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            Path target = dir.resolve(storedName);
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return date + "/" + storedName;
        } catch (IOException e) {
            throw new IllegalStateException("文件保存失败：" + e.getMessage(), e);
        }
    }

    /** 根据相对路径读取文件，校验路径防止目录穿越 */
    public Path resolve(String relativePath) {
        if (relativePath == null || relativePath.trim().isEmpty()) {
            throw new IllegalStateException("文件不存在");
        }
        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalStateException("非法文件路径");
        }
        if (!Files.exists(target)) {
            throw new IllegalStateException("文件不存在或已被清理");
        }
        return target;
    }

    /** 删除已保存的附件（仅允许删除 upload-dir 下的文件） */
    public void deleteIfExists(String relativePath) {
        if (relativePath == null || relativePath.trim().isEmpty()) {
            return;
        }
        try {
            Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
            Path target = root.resolve(relativePath).normalize();
            if (target.startsWith(root)) {
                Files.deleteIfExists(target);
            }
        } catch (IOException ignored) {
            // 附件清理失败不影响主业务
        }
    }

    public String getUploadDir() {
        return uploadDir;
    }
}
