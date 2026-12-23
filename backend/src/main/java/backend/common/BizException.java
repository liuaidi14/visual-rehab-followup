package backend.common;

import lombok.Getter;

/**
 * 可预期的业务异常：越权、状态不合法、参数校验不通过等。
 *
 * <p>和 {@link RuntimeException} 的区别在于带上语义化 code，并且由
 * {@link GlobalExceptionHandler} 原样落到 HTTP 状态码上。
 * 之前所有异常统一返回 HTTP 200 + code=500，越权访问看起来跟服务器崩溃一样，
 * 排查问题和对接前端都会误判。
 */
@Getter
public class BizException extends RuntimeException {

    /** 建议用 400 / 403 / 404 / 409 这类语义化状态码 */
    private final int code;

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    /** 越权访问：已登录但没有这份数据的权限 */
    public static BizException forbidden(String message) {
        return new BizException(403, message);
    }

    /** 参数或业务状态不合法 */
    public static BizException badRequest(String message) {
        return new BizException(400, message);
    }
}
