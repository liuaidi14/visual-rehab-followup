package backend.schedule;

import backend.service.AlertService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 预警扫描定时任务
 * 独立组件，通过 AlertService 代理调用，保证事务生效
 */
@Slf4j
@Component
public class AlertScanTask {

    @Autowired
    private AlertService alertService;

    /**
     * 每日凌晨 1 点执行
     */
    @Scheduled(cron = "0 0 1 * * ?")
    public void scan() {
        log.info("【预警扫描】定时任务开始");
        try {
            Map<String, Object> result = alertService.scanAll();
            log.info("【预警扫描】完成: {}", result);
        } catch (Exception e) {
            log.error("【预警扫描】执行失败", e);
        }
    }
}
