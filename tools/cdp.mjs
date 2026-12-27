// 开发期测试脚本：通过 WebView 远程调试（CDP）在模拟器页面中执行 JS。
// 用法: node cdp.mjs <port> <jsFile> [navigateUrl] [waitMs]
import fs from 'fs';

const port = process.argv[2] || '9222';
const jsFile = process.argv[3];
const nav = process.argv[4] || '';
const waitMs = parseInt(process.argv[5] || '9000', 10);

const list = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
const page = list.find((p) => p.type === 'page') || list[0];
if (!page) {
  console.log('NO_PAGE', JSON.stringify(list));
  process.exit(1);
}
console.log('TARGET:', page.url, '| title:', page.title);

const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const send = (method, params = {}) =>
  new Promise((res) => {
    const mid = ++id;
    pending.set(mid, res);
    ws.send(JSON.stringify({ id: mid, method, params }));
  });

ws.onmessage = (ev) => {
  try {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) {
      pending.get(msg.id)(msg);
      pending.delete(msg.id);
    }
  } catch (e) {}
};

await new Promise((res) => (ws.onopen = res));

if (nav) {
  await send('Page.enable');
  await send('Page.navigate', { url: nav });
  await new Promise((r) => setTimeout(r, waitMs));
  // 等待页面基本就绪
  for (let i = 0; i < 10; i++) {
    const st = await send('Runtime.evaluate', { expression: 'document.readyState', returnByValue: true });
    if (st.result?.result?.value === 'complete') break;
    await new Promise((r) => setTimeout(r, 1000));
  }
}

const js = fs.readFileSync(jsFile, 'utf8');
const r = await send('Runtime.evaluate', { expression: js, returnByValue: true, awaitPromise: true });
if (r.result?.exceptionDetails) {
  console.log('EXCEPTION:', JSON.stringify(r.result.exceptionDetails).slice(0, 800));
} else {
  const v = r.result?.result?.value;
  console.log('RESULT:', typeof v === 'string' ? v : JSON.stringify(v));
}
ws.close();
process.exit(0);