package backend.mapper;

import backend.entity.PatientDoctor;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PatientDoctorMapper extends BaseMapper<PatientDoctor> {
}
