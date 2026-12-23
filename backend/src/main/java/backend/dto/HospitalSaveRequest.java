package backend.dto;

import lombok.Data;

/**
 * 医院/机构新增编辑
 */
@Data
public class HospitalSaveRequest {
    private String hospitalName;
    private String regionCode;
    private String address;
    private String contactName;
    private String contactPhone;
    private Integer status;
}
