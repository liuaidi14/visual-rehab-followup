package backend.controller;

import backend.common.Result;
import backend.service.FileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Tag(name = "文件上传")
@RestController
@RequestMapping("/file")
public class FileController {

    @Autowired
    private FileService fileService;

    @Operation(summary = "上传文件（图片/PDF），返回访问地址")
    @PostMapping("/upload")
    public Result<String> upload(@RequestParam("file") MultipartFile file,
                                 @RequestParam(value = "subDir", required = false) String subDir) {
        String url = fileService.upload(file, subDir);
        log.info("文件上传成功: {}", url);
        return Result.success(url);
    }

    @Operation(summary = "删除文件")
    @DeleteMapping
    public Result<String> delete(@RequestParam("url") String url) {
        fileService.delete(url);
        return Result.success("删除成功");
    }
}
