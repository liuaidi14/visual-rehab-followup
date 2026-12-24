/**
 * WebSocket 冒烟脚本：连上开发服务器（5173）的 /ws 代理，打印收到的事件。
 *
 *   node scripts/ws-probe.mjs <token> [seconds]
 *
 * token 从登录接口取：
 *   curl -s -X POST http://127.0.0.1:5173/api/user/login \
 *     -H 'Content-Type: application/json' \
 *     -d '{"username":"ai_test","password":"123456"}'
 */
const token = process.argv[2]
const seconds = Number(process.argv[3] || 10)

if (!token) {
  console.error('usage: node scripts/ws-probe.mjs <token> [seconds]')
  process.exit(1)
}

const url = `ws://127.0.0.1:5173/ws/workbench?token=${encodeURIComponent(token)}`
const ws = new WebSocket(url)
const startedAt = Date.now()

const stamp = () => `+${String(Date.now() - startedAt).padStart(5, ' ')}ms`

ws.onopen = () => {
  console.log(`${stamp()} OPEN`)
  ws.send(JSON.stringify({ type: 'ping' }))
}

ws.onmessage = (event) => {
  const parsed = JSON.parse(event.data)
  console.log(`${stamp()} ${parsed.event.padEnd(12)} ${JSON.stringify(parsed.data)}`)
}

ws.onerror = () => console.log(`${stamp()} ERROR`)
ws.onclose = () => console.log(`${stamp()} CLOSE`)

setTimeout(() => {
  ws.close()
  process.exit(0)
}, seconds * 1000)
