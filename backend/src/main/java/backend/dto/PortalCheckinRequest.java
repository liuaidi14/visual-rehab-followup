package backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 患者每日训练打卡
 *
 * 视觉康复的依从性由三件事决定：训练做没做、遮盖/戴镜到位不到位、户外够不够。
 * 这三项直接对应弱视遮盖、近视防控、斜视训练三条主线，任一长期缺位都意味着康复效果打折。
 */
@Data
public class PortalCheckinRequest {

    @Schema(description = "训练完成情况 1-按量完成 2-完成一部分 3-基本没做")
    private Integer training;

    @Schema(description = "遮盖或戴镜时长 1-全程按要求 2-基本做到 3-大部分没做到")
    private Integer wear;

    @Schema(description = "户外活动时长 1-2 小时以上 2-1 到 2 小时 3-不足 1 小时")
    private Integer outdoor;

    @Schema(description = "想补充的话")
    private String note;
}
