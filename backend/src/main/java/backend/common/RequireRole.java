package backend.common;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 角色鉴权注解，标注在 Controller 方法上，限制可访问的角色
 * 角色：1-患者 2-随访顾问 3-医生 4-管理员 5-区域经理
 * 例：@RequireRole({3, 4}) 只允许医生和管理员访问
 * 方法级注解优先于类级：类级放开 {2,3,4,5} 让区域经理只读，写操作方法上标 {2,3,4} 即可拦住他
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRole {
    int[] value();
}
