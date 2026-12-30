# 演示操作视频流水线

故事 1「核心成交链路」操作视频的可复现录制与渲染脚本：Playwright 驱动真实页面并逐动作抓帧，带虚拟光标与点击涟漪；ffmpeg 合成为 1920×1080 / 30fps 的 H.264 成片，烧录角色账号角标、步骤进度与中文字幕。

## 文件

| 文件 | 作用 |
| --- | --- |
| `story1.json` | 13 个动作的角色/账号、字幕文案、片头片尾文案与时长 |
| `record.mjs` | 登录 5 个演示账号、按脚本操作并抓取每个动作片段；写入 `.work/manifest.json` 与 `.work/frames/` |
| `render.mjs` | 按 30fps 采样帧、生成片头片尾与字幕/角标叠加层、合成 `out/story1-core.mp4` 与 `story1-core.srt` |
| `story1-core.srt` | 成片字幕（由 `render.mjs` 生成） |
| `out/story1-core.mp4` | 成片（不入 Git） |

## 依赖

- Node.js 24、pnpm
- 本机 Google Chrome（Playwright `channel: 'chrome'`）
- `ffmpeg` / `ffprobe`
- 本地 demo 前后端：`http://127.0.0.1:5173`（前端）与 `http://127.0.0.1:8080`（后端）

## 运行

```bash
# 1. 启动 demo 前后端（需要干净种子数据时，先执行 make demo-reset 重置 erp_demo 数据库与 Redis DB 0，并确认 8080/5173 已释放）
make demo-up

# 2. 安装录制依赖
pnpm --dir demo-video install

# 3. 录制并渲染（DEMO_PASSWORD 使用本地 demo 账号的统一密码，不要写入脚本）
DEMO_PASSWORD="$(sed -n "s/^const PASSWORD = '\(.*\)'$/\1/p" e2e/scripted-demo.spec.ts)" pnpm --dir demo-video build
```

也可以分开执行：`pnpm --dir demo-video record` 只抓帧，`pnpm --dir demo-video render` 重新合成（无需重录）。

- 录制前请确保演示数据是干净的种子状态；每次录制会自动生成新的 `VIN-DEMO-xxxxxx`，并完成入库、锁车、收款复核、PDI 与交车。
- 每个动作片段目标 3–5 秒：开头短暂停顿 → 操作 → 结果画面停留；`render.mjs` 会校验每个片段时长，超过范围直接报错。
- 画面规格：1920×1080、30fps、无音轨；字幕同时烧录进画面并输出 `.srt`；角色账号与步骤进度常驻左上角。

## 校验

```bash
ffprobe -v error -select_streams v:0 \
  -show_entries stream=width,height,r_frame_rate,nb_frames:format=duration,size \
  -of default=nw=1 demo-video/out/story1-core.mp4
```

当前成片：`1920x1080`、`30/1` fps、`1760` 帧、`58.67s`；片头 2.6s + 13 个动作片段 53.1 秒（每段 3.67–4.63s）+ 片尾 3.0s。
