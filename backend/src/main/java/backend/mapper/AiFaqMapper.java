package backend.mapper;

import backend.entity.AiFaq;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AiFaqMapper extends BaseMapper<AiFaq> {

    /**
     * 命中计数 +1，用于知识库热度运营（指导内容补充优先级）
     */
    @Update("UPDATE ai_faqs SET hit_count = hit_count + 1 WHERE id = #{id}")
    int increaseHit(@Param("id") Long id);
}
