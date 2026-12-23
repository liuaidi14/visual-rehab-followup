package backend.ws;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 推送给前端的事件信封：{ event, data, ts }
 *
 * <p>前端统一按 event 分支处理，data 里放该事件的业务字段。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WsEvent {

    /** connected / pong / alert / ai_transfer / todo_refresh / error */
    private String event;

    private Object data;

    private long ts;

    public static WsEvent of(String event, Object data) {
        return new WsEvent(event, data, System.currentTimeMillis());
    }
}
