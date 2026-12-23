package backend.service;

import org.springframework.web.multipart.MultipartFile;

public interface FileService {

    /**
     * 上传文件
     * @param file 文件
     * @param subDir 业务子目录（如 medical）
     * @return 可访问的相对路径或完整 URL
     */
    String upload(MultipartFile file, String subDir);

    /** 删除文件 */
    void delete(String url);
}
