import fs from 'node:fs'
import path from 'node:path'

export interface DemoShot {
  file: string
  caption: string
}

export interface DemoStep {
  title: string
  body: string
  shots?: DemoShot[]
  callout?: string
}

export interface DemoStory {
  dir: string
  title: string
  summary: string
  audience: string
  duration: string
  accounts: string[]
  steps: DemoStep[]
}

const STYLE = `
:root { color-scheme: light; }
* { box-sizing: border-box; }
body {
  margin: 0;
  background: #f5f6f8;
  color: #1c2330;
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif;
  line-height: 1.65;
}
header {
  background: linear-gradient(135deg, #17233b 0%, #27406b 100%);
  color: #fff;
  padding: 40px 24px 32px;
}
header .inner, main { max-width: 1080px; margin: 0 auto; }
header .eyebrow { font-size: 13px; letter-spacing: .12em; opacity: .72; text-transform: uppercase; }
header h1 { margin: 8px 0 10px; font-size: 30px; line-height: 1.3; }
header p { margin: 0; max-width: 760px; opacity: .86; }
.meta { display: flex; flex-wrap: wrap; gap: 10px 22px; margin-top: 18px; font-size: 13px; opacity: .9; }
.meta span { background: rgba(255,255,255,.12); padding: 4px 10px; border-radius: 999px; }
main { padding: 28px 24px 56px; }
.overview {
  background: #fff;
  border: 1px solid #e3e7ee;
  border-radius: 14px;
  padding: 20px 24px;
  margin-bottom: 26px;
}
.overview h2 { margin: 0 0 10px; font-size: 17px; }
.overview ul { margin: 0; padding-left: 20px; }
.overview li { margin: 4px 0; }
ol.steps { list-style: none; margin: 0; padding: 0; }
ol.steps > li {
  background: #fff;
  border: 1px solid #e3e7ee;
  border-radius: 14px;
  padding: 22px 24px;
  margin-bottom: 20px;
}
.step-head { display: flex; align-items: baseline; gap: 12px; }
.step-no {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: #27406b;
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  font-weight: 600;
}
.step-head h2 { margin: 0; font-size: 19px; }
.step-body { margin: 10px 0 0 42px; color: #364152; }
.callout {
  margin: 14px 0 0 42px;
  padding: 10px 14px;
  background: #eef4ff;
  border-left: 3px solid #3b6fd4;
  border-radius: 6px;
  color: #263a61;
  font-size: 14px;
}
figure { margin: 16px 0 0 42px; }
figure img {
  display: block;
  width: 100%;
  height: auto;
  border: 1px solid #d7dce5;
  border-radius: 10px;
  box-shadow: 0 6px 18px rgba(20, 32, 56, .08);
}
figcaption { margin-top: 7px; font-size: 13px; color: #647084; }
footer { max-width: 1080px; margin: 0 auto; padding: 0 24px 40px; color: #7a8598; font-size: 12px; }
@media (max-width: 720px) {
  .step-body, .callout, figure { margin-left: 0; }
  header h1 { font-size: 24px; }
}
`

function escapeHtml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
}

export function writeStoryHtml(story: DemoStory, generatedAt: string): string {
  const dir = path.resolve(process.cwd(), 'demo-screenshots', story.dir)
  fs.mkdirSync(dir, { recursive: true })

  const stepsHtml = story.steps
    .map((step, index) => {
      const figures = (step.shots ?? [])
        .map((shot) => {
          const file = path.join(dir, shot.file)
          const data = fs.readFileSync(file).toString('base64')
          return `<figure><img src="data:image/png;base64,${data}" alt="${escapeHtml(shot.caption)}"><figcaption>${escapeHtml(shot.caption)}</figcaption></figure>`
        })
        .join('\n')
      const callout = step.callout
        ? `<div class="callout">${escapeHtml(step.callout)}</div>`
        : ''
      return `<li>
  <div class="step-head"><span class="step-no">${index + 1}</span><h2>${escapeHtml(step.title)}</h2></div>
  <div class="step-body">${escapeHtml(step.body)}</div>
  ${callout}
  ${figures}
</li>`
    })
    .join('\n')

  const accounts = story.accounts.map((item) => `<li>${escapeHtml(item)}</li>`).join('')
  const html = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(story.title)} · LD Car Dealer ERP Demo</title>
<style>${STYLE}</style>
</head>
<body>
<header>
  <div class="inner">
    <div class="eyebrow">LD Car Dealer ERP · Demo 演示流程</div>
    <h1>${escapeHtml(story.title)}</h1>
    <p>${escapeHtml(story.summary)}</p>
    <div class="meta">
      <span>听众：${escapeHtml(story.audience)}</span>
      <span>建议时长：${escapeHtml(story.duration)}</span>
      <span>生成时间：${escapeHtml(generatedAt)}</span>
    </div>
  </div>
</header>
<main>
  <section class="overview">
    <h2>演示账号</h2>
    <ul>${accounts}</ul>
  </section>
  <ol class="steps">
${stepsHtml}
  </ol>
</main>
<footer>本页由 <code>make demo-verify</code> 在重置后的 <code>erp_demo</code> 演示数据（Docker MySQL 8.0 + Redis 7）上实际运行生成；截图来自本次运行，内嵌于本文件，可离线打开。</footer>
</body>
</html>
`
  const target = path.join(dir, 'index.html')
  fs.writeFileSync(target, html, 'utf8')
  return target
}
