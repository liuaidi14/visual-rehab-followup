package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 医院/机构返回
 */
@Data
public class HospitalVO {
    private Long id;
    private String hospitalName;
    private String regionCode;
    private String address;
    private String contactName;
    private String contactPhone;
    private Integer status;
    private Long patientCount;
    private LocalDateTime createTime;
}
