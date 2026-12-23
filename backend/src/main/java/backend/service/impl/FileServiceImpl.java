package backend.service.impl;

import backend.config.FileProperties;
import backend.config.OssProperties;
import backend.service.FileService;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class FileServiceImpl implements FileService {

    /** 允许的扩展名 */
    private static final List<String> ALLOWED_EXT = Arrays.asList(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "pdf");

    @Autowired
    private FileProperties fileProperties;

    @Autowired
    private OssProperties ossProperties;

    @Override
    public String upload(MultipartFile file, String subDir) {
        if (file == null || file.isEmpty()) {
            throw new RuntimeException("上传文件不能为空");
        }
        if (file.getSize() > fileProperties.getMaxSize()) {
            throw new RuntimeException("文件大小不能超过 " + (fileProperties.getMaxSize() / 1024 / 1024) + "MB");
        }

        String ext = getExtension(file.getOriginalFilename());
        if (!ALLOWED_EXT.contains(ext)) {
            throw new RuntimeException("仅支持图片或 PDF 文件");
        }

        String datePath = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String bizDir = StringUtils.hasText(subDir) ? subDir.replaceAll("[^a-zA-Z0-9_-]", "") : "common";
        String objectKey = bizDir + "/" + datePath + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;

        if ("oss".equalsIgnoreCase(fileProperties.getType())) {
            return uploadToOss(file, objectKey);
        }
        return uploadToLocal(file, objectKey);
    }

    @Override
    public void delete(String url) {
        if (!StringUtils.hasText(url)) {
            return;
        }
        try {
            if ("oss".equalsIgnoreCase(fileProperties.getType()) && ossProperties.isConfigured()) {
                String key = extractOssKey(url);
                if (key != null) {
                    OSS client = buildClient();
                    try {
                        client.deleteObject(ossProperties.getBucketName(), key);
                    } finally {
                        client.shutdown();
                    }
                }
                return;
            }
            // 本地删除
            String prefix = fileProperties.getAccessPrefix();
            if (url.startsWith(prefix)) {
                String relative = url.substring(prefix.length());
                Path path = Paths.get(fileProperties.getLocalPath(), relative).normalize();
                Files.deleteIfExists(path);
            }
        } catch (Exception e) {
            log.warn("删除文件失败: {}", url, e);
        }
    }

    // ==================== 私有方法 ====================

    private String uploadToLocal(MultipartFile file, String objectKey) {
        try {
            Path root = Paths.get(fileProperties.getLocalPath()).toAbsolutePath().normalize();
            Path target = root.resolve(objectKey).normalize();
            if (!target.startsWith(root)) {
                throw new RuntimeException("非法文件路径");
            }
            Files.createDirectories(target.getParent());
            file.transferTo(target.toFile());
            String url = fileProperties.getAccessPrefix() + "/" + objectKey;
            log.info("本地存储上传成功: {}", url);
            return url;
        } catch (IOException e) {
            log.error("本地存储上传失败", e);
            throw new RuntimeException("文件保存失败");
        }
    }

    private String uploadToOss(MultipartFile file, String objectKey) {
        if (!ossProperties.isConfigured()) {
            throw new RuntimeException("OSS 未配置访问凭证，请检查 aliyun.oss.access-key-id/secret");
        }
        OSS client = buildClient();
        try (InputStream in = file.getInputStream()) {
            client.putObject(ossProperties.getBucketName(), objectKey, in);
            String url;
            if (StringUtils.hasText(ossProperties.getDomain())) {
                url = trimSlash(ossProperties.getDomain()) + "/" + objectKey;
            } else {
                String endpoint = ossProperties.getEndpoint()
                        .replace("https://", "").replace("http://", "");
                url = "https://" + ossProperties.getBucketName() + "." + endpoint + "/" + objectKey;
            }
            log.info("OSS 上传成功: {}", url);
            return url;
        } catch (IOException e) {
            log.error("OSS 上传失败", e);
            throw new RuntimeException("文件上传失败");
        } finally {
            client.shutdown();
        }
    }

    private OSS buildClient() {
        return new OSSClientBuilder().build(
                ossProperties.getEndpoint(),
                ossProperties.getAccessKeyId(),
                ossProperties.getAccessKeySecret());
    }

    private String extractOssKey(String url) {
        int idx = url.indexOf(".aliyuncs.com/");
        if (idx > 0) {
            return url.substring(idx + ".aliyuncs.com/".length());
        }
        if (StringUtils.hasText(ossProperties.getDomain()) && url.startsWith(ossProperties.getDomain())) {
            return url.substring(trimSlash(ossProperties.getDomain()).length() + 1);
        }
        return null;
    }

    private String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private String getExtension(String filename) {
        if (!StringUtils.hasText(filename) || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
    }
}
