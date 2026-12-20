import { chromium } from '@playwright/test'
import { spawnSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url))
const WORK_DIR = path.join(SCRIPT_DIR, '.work')
const MANIFEST_PATH = path.join(WORK_DIR, 'manifest.json')
const RENDER_DIR = path.join(WORK_DIR, 'render')
const OUT_DIR = path.join(SCRIPT_DIR, 'out')

const FPS = 30
const WIDTH = 1920
const HEIGHT = 1080
const MIN_SECONDS = 3.0
const MAX_SECONDS = 5.0

const config = JSON.parse(fs.readFileSync(path.join(SCRIPT_DIR, 'story1.json'), 'utf8'))
const outputBase = config.id
const outputVideo = path.join(OUT_DIR, `${outputBase}.mp4`)
const outputSrt = path.join(SCRIPT_DIR, `${outputBase}.srt`)
const outputSrtCopy = path.join(OUT_DIR, `${outputBase}.srt`)

const ACCENTS = { A: '#1f6feb', B: '#0f766e' }
const FONT_STACK = '"PingFang SC", "Hiragino Sans GB", "Noto Sans SC", "Microsoft YaHei", sans-serif'

function escapeHtml(value) {
  return String(value)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { encoding: 'utf8', ...options })
  if (result.status !== 0) {
    console.error(`[command failed] ${command} ${args.join(' ')}`)
    if (result.stderr) console.error(result.stderr)
    throw new Error(`command failed with status ${result.status}`)
  }
  return result.stdout
}

function ffmpeg(args) {
  run('ffmpeg', ['-hide_banner', '-loglevel', 'error', '-y', ...args])
}

function probe(file) {
  const output = run('ffprobe', [
    '-v', 'error',
    '-select_streams', 'v:0',
    '-show_entries', 'stream=width,height,nb_frames,r_frame_rate:format=duration,size',
    '-of', 'json',
    file,
  ])
  return JSON.parse(output)
}

function srtTime(seconds) {
  const totalMs = Math.round(seconds * 1000)
  const ms = totalMs % 1000
  const totalSeconds = Math.floor(totalMs / 1000)
  const s = totalSeconds % 60
  const m = Math.floor(totalSeconds / 60) % 60
  const h = Math.floor(totalSeconds / 3600)
  const pad = (value, size = 2) => String(value).padStart(size, '0')
  return `${pad(h)}:${pad(m)}:${pad(s)},${pad(ms, 3)}`
}

function pageShell(body, extraCss = '') {
  return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<style>
  * { box-sizing: border-box; }
  html, body {
    margin: 0; width: ${WIDTH}px; height: ${HEIGHT}px; overflow: hidden;
    font-family: ${FONT_STACK}; -webkit-font-smoothing: antialiased; text-rendering: geometricPrecision;
  }
  ${extraCss}
</style>
</head>
<body>${body}</body>
</html>`
}

function introHtml(intro) {
  const steps = ['采购入库', '锁车建单', '出纳复核', 'PDI 合格', '交车转档']
  const cards = steps.map((name, index) => {
    const arrow = index < steps.length - 1 ? '<div class="arrow">→</div>' : ''
    return `<div class="step-card"><span class="num">${String(index + 1).padStart(2, '0')}</span><span class="name">${escapeHtml(name)}</span></div>${arrow}`
  }).join('')
  return pageShell(`
    <main class="intro">
      <div class="pill"><span class="dot"></span>${escapeHtml(intro.eyebrow)}</div>
      <div class="story">故事一</div>
      <h1>${escapeHtml(intro.title)}</h1>
      <div class="steps">${cards}</div>
    </main>
    <footer>${escapeHtml(intro.footer)}</footer>
  `, `
    html, body { background: #f6f8fc; color: #0f172a; }
    body {
      background:
        radial-gradient(900px 620px at 10% 6%, rgba(31, 111, 235, .16), transparent 62%),
        radial-gradient(900px 620px at 90% 94%, rgba(15, 118, 110, .13), transparent 62%),
        #f6f8fc;
    }
    body::before {
      content: ""; position: absolute; inset: 0;
      background-image: radial-gradient(rgba(15, 23, 42, .07) 1px, transparent 1px);
      background-size: 40px 40px;
      mask-image: radial-gradient(ellipse at center, rgba(0,0,0,.8), transparent 78%);
      pointer-events: none;
    }
    .intro {
      position: relative; height: 100%; display: flex; flex-direction: column;
      align-items: center; justify-content: center; padding-bottom: 36px;
    }
    .pill {
      display: inline-flex; align-items: center; gap: 14px;
      background: rgba(255, 255, 255, .78); border: 1px solid rgba(15, 23, 42, .08);
      color: #334155; font-size: 28px; font-weight: 600; letter-spacing: .04em;
      padding: 14px 30px; border-radius: 999px; box-shadow: 0 12px 34px rgba(15, 23, 42, .06);
    }
    .pill .dot { width: 12px; height: 12px; border-radius: 50%; background: #1f6feb; box-shadow: 0 0 0 6px rgba(31, 111, 235, .14); }
    .story { margin-top: 54px; color: #1f6feb; font-size: 32px; font-weight: 700; letter-spacing: .34em; padding-left: .34em; }
    h1 { margin: 14px 0 62px; font-size: 128px; line-height: 1.08; font-weight: 700; letter-spacing: -.03em; }
    .steps { display: flex; align-items: center; justify-content: center; gap: 18px; }
    .step-card {
      display: flex; align-items: center; gap: 16px;
      background: rgba(255, 255, 255, .86); border: 1px solid rgba(15, 23, 42, .08);
      border-radius: 22px; padding: 24px 30px; box-shadow: 0 18px 44px rgba(15, 23, 42, .07);
    }
    .step-card .num { color: #1f6feb; font-size: 24px; font-weight: 700; letter-spacing: .04em; }
    .step-card .name { color: #0f172a; font-size: 33px; font-weight: 600; white-space: nowrap; }
    .arrow { color: #94a3b8; font-size: 32px; font-weight: 500; }
    footer { position: absolute; left: 0; right: 0; bottom: 56px; text-align: center; color: #64748b; font-size: 26px; letter-spacing: .06em; }
  `)
}

function outroHtml(outro) {
  const cards = outro.points.map((text, index) => `
    <div class="point">
      <div class="pnum">${String(index + 1).padStart(2, '0')}</div>
      <div class="ptext">${escapeHtml(text).replaceAll('\n', '<br />')}</div>
    </div>`).join('')
  return pageShell(`
    <main class="outro">
      <div class="pill"><span class="dot"></span>${escapeHtml(outro.eyebrow)}</div>
      <h1>${escapeHtml(outro.title)}</h1>
      <div class="points">${cards}</div>
    </main>
    <footer>LD CAR DEALER ERP · 故事一：核心成交链路</footer>
  `, `
    html, body { background: #f6f8fc; color: #0f172a; }
    body {
      background:
        radial-gradient(900px 620px at 12% 8%, rgba(15, 118, 110, .14), transparent 60%),
        radial-gradient(900px 620px at 88% 92%, rgba(31, 111, 235, .15), transparent 60%),
        #f6f8fc;
    }
    body::before {
      content: ""; position: absolute; inset: 0;
      background-image: radial-gradient(rgba(15, 23, 42, .07) 1px, transparent 1px);
      background-size: 40px 40px;
      mask-image: radial-gradient(ellipse at center, rgba(0,0,0,.8), transparent 78%);
    }
    .outro { position: relative; height: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center; padding-bottom: 26px; }
    .pill {
      display: inline-flex; align-items: center; gap: 14px;
      background: rgba(255, 255, 255, .8); border: 1px solid rgba(15, 23, 42, .08);
      color: #334155; font-size: 28px; font-weight: 600; letter-spacing: .04em;
      padding: 14px 30px; border-radius: 999px; box-shadow: 0 12px 34px rgba(15, 23, 42, .06);
    }
    .pill .dot { width: 12px; height: 12px; border-radius: 50%; background: #0f766e; box-shadow: 0 0 0 6px rgba(15, 118, 110, .14); }
    h1 { margin: 36px 0 66px; font-size: 88px; line-height: 1.1; font-weight: 700; letter-spacing: -.025em; }
    .points { display: flex; gap: 28px; align-items: stretch; justify-content: center; }
    .point {
      width: 384px; min-height: 236px;
      background: rgba(255, 255, 255, .86); border: 1px solid rgba(15, 23, 42, .08);
      border-radius: 26px; padding: 30px 32px; box-shadow: 0 20px 50px rgba(15, 23, 42, .07);
      display: flex; flex-direction: column; gap: 20px;
    }
    .pnum { color: #1f6feb; font-size: 30px; font-weight: 700; letter-spacing: .06em; }
    .ptext { color: #0f172a; font-size: 34px; line-height: 1.45; font-weight: 600; }
    footer { position: absolute; left: 0; right: 0; bottom: 54px; text-align: center; color: #64748b; font-size: 26px; letter-spacing: .06em; }
  `)
}

function overlayHtml(step, index, total) {
  const accent = ACCENTS[step.tenant] ?? ACCENTS.A
  const role = `${step.role} · ${step.account}`
  return pageShell(`
    <div class="badge">
      <div class="role"><span class="dot"></span>${escapeHtml(role)}</div>
      <div class="step">${String(index + 1).padStart(2, '0')} / ${String(total).padStart(2, '0')}</div>
    </div>
    <div class="subtitle">${escapeHtml(step.subtitle)}</div>
  `, `
    html, body { background: transparent; }
    .badge {
      position: absolute; top: 14px; left: 20px;
      display: flex; align-items: stretch; overflow: hidden;
      border-radius: 999px; box-shadow: 0 10px 30px rgba(15, 23, 42, .22);
      font-size: 26px; line-height: 1;
    }
    .role {
      display: flex; align-items: center; gap: 12px;
      background: rgba(15, 23, 42, .9); color: #fff;
      padding: 14px 24px 14px 22px; font-weight: 600; letter-spacing: .015em; white-space: nowrap;
    }
    .role .dot { width: 11px; height: 11px; border-radius: 50%; background: ${accent}; box-shadow: 0 0 0 5px ${accent}33; flex: none; }
    .step {
      display: flex; align-items: center;
      background: ${accent}; color: #fff;
      padding: 14px 22px; font-weight: 700; letter-spacing: .05em; white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
    .subtitle {
      position: absolute; left: 50%; bottom: 46px; transform: translateX(-50%);
      background: rgba(15, 23, 42, .9); color: #fff;
      font-size: 41px; line-height: 1.2; font-weight: 600; letter-spacing: .015em;
      padding: 19px 46px 21px; border-radius: 18px; white-space: nowrap;
      box-shadow: 0 16px 42px rgba(15, 23, 42, .26);
    }
  `)
}

async function main() {
  if (!fs.existsSync(MANIFEST_PATH)) throw new Error(`manifest not found: ${MANIFEST_PATH}. Run record first.`)
  const manifest = JSON.parse(fs.readFileSync(MANIFEST_PATH, 'utf8'))
  const clipsById = new Map(manifest.clips.map((clip) => [clip.id, clip]))

  for (const step of config.steps) {
    const clip = clipsById.get(step.id)
    if (!clip) throw new Error(`clip missing from manifest: ${step.id}`)
    if (clip.duration < MIN_SECONDS || clip.duration > MAX_SECONDS) {
      throw new Error(`clip ${step.id} duration ${clip.duration}s is outside ${MIN_SECONDS}-${MAX_SECONDS}s`)
    }
  }

  fs.rmSync(RENDER_DIR, { recursive: true, force: true })
  fs.mkdirSync(RENDER_DIR, { recursive: true })
  fs.mkdirSync(OUT_DIR, { recursive: true })
  const assetsDir = path.join(RENDER_DIR, 'assets')
  const seqDir = path.join(RENDER_DIR, 'seq')
  fs.mkdirSync(assetsDir, { recursive: true })
  fs.mkdirSync(seqDir, { recursive: true })

  const browser = await chromium.launch({ channel: 'chrome', headless: true })
  const page = await browser.newPage({ viewport: { width: WIDTH, height: HEIGHT }, deviceScaleFactor: 1 })

  async function shot(html, filePath, options = {}) {
    await page.setContent(html, { waitUntil: 'load' })
    await page.evaluate(() => document.fonts.ready)
    await page.screenshot({ path: filePath, type: 'png', ...options })
  }

  // 1) cards + subtitle overlays
  const introPng = path.join(assetsDir, 'intro.png')
  const outroPng = path.join(assetsDir, 'outro.png')
  await shot(introHtml(config.intro), introPng)
  await shot(outroHtml(config.outro), outroPng)
  for (let i = 0; i < config.steps.length; i += 1) {
    const step = config.steps[i]
    await shot(overlayHtml(step, i, config.steps.length), path.join(assetsDir, `overlay-${step.id}.png`), { omitBackground: true })
  }
  await browser.close()

  // 2) encode intro/outro
  const segments = []
  const introFrames = Math.round(config.intro.duration * FPS)
  const outroFrames = Math.round(config.outro.duration * FPS)
  const introMp4 = path.join(RENDER_DIR, '00-intro.mp4')
  const outroMp4 = path.join(RENDER_DIR, '99-outro.mp4')
  const encodeStill = (png, frames, output) => {
    ffmpeg([
      '-framerate', String(FPS), '-loop', '1', '-i', png,
      '-frames:v', String(frames), '-r', String(FPS),
      '-vf', `scale=${WIDTH}:${HEIGHT}:flags=lanczos,format=yuv420p`,
      '-c:v', 'libx264', '-preset', 'medium', '-crf', '18', '-profile:v', 'high', '-level', '4.1',
      '-movflags', '+faststart', '-an', output,
    ])
  }
  encodeStill(introPng, introFrames, introMp4)
  encodeStill(outroPng, outroFrames, outroMp4)
  segments.push({ file: introMp4, frames: introFrames, kind: 'intro' })

  // 3) clips
  const timeline = []
  let cursorSeconds = introFrames / FPS

  for (let i = 0; i < config.steps.length; i += 1) {
    const step = config.steps[i]
    const clip = clipsById.get(step.id)
    const totalFrames = Math.round(clip.duration * FPS)
    const clipDir = path.join(seqDir, step.id)
    fs.mkdirSync(clipDir, { recursive: true })

    let frameIndex = 0
    for (let k = 0; k < totalFrames; k += 1) {
      const t = k / FPS
      while (frameIndex + 1 < clip.frames.length && clip.frames[frameIndex + 1].t <= t + 0.0001) {
        frameIndex += 1
      }
      const source = path.resolve(WORK_DIR, clip.frames[frameIndex].file)
      fs.symlinkSync(source, path.join(clipDir, `${String(k).padStart(5, '0')}.png`))
    }

    const overlay = path.join(assetsDir, `overlay-${step.id}.png`)
    const clipMp4 = path.join(RENDER_DIR, `${String(i + 1).padStart(2, '0')}-${step.id}.mp4`)
    ffmpeg([
      '-framerate', String(FPS),
      '-i', path.join(clipDir, '%05d.png'),
      '-i', overlay,
      '-filter_complex', `[0:v][1:v]overlay=0:0:format=auto,scale=${WIDTH}:${HEIGHT}:flags=lanczos,format=yuv420p`,
      '-frames:v', String(totalFrames),
      '-r', String(FPS),
      '-c:v', 'libx264', '-preset', 'medium', '-crf', '18', '-profile:v', 'high', '-level', '4.1',
      '-movflags', '+faststart', '-an', clipMp4,
    ])
    const duration = totalFrames / FPS
    segments.push({ file: clipMp4, frames: totalFrames, kind: 'clip', id: step.id })
    timeline.push({
      index: i + 1,
      id: step.id,
      start: cursorSeconds,
      end: cursorSeconds + duration,
      duration,
      subtitle: step.subtitle,
    })
    cursorSeconds += duration
    console.log(`[render] ${step.id}: ${duration.toFixed(2)}s (${totalFrames} frames)`)
  }

  segments.push({ file: outroMp4, frames: outroFrames, kind: 'outro' })
  const outroDuration = outroFrames / FPS
  const totalDuration = cursorSeconds + outroDuration

  // 4) concat
  const concatList = path.join(RENDER_DIR, 'concat.txt')
  fs.writeFileSync(concatList, segments.map((segment) => `file '${segment.file.replaceAll("'", "'\\''")}'`).join('\n') + '\n')
  ffmpeg([
    '-f', 'concat', '-safe', '0', '-i', concatList,
    '-c', 'copy', '-movflags', '+faststart', '-an', outputVideo,
  ])

  // 5) SRT + copy in out/
  const srt = timeline.map((item) => [
    String(item.index),
    `${srtTime(item.start)} --> ${srtTime(item.end)}`,
    item.subtitle,
    '',
  ].join('\n')).join('\n')
  fs.writeFileSync(outputSrt, srt)
  fs.writeFileSync(outputSrtCopy, srt)
  fs.writeFileSync(path.join(RENDER_DIR, 'timeline.json'), JSON.stringify({
    storyId: config.id,
    intro: config.intro.duration,
    outro: outroDuration,
    total: totalDuration,
    clips: timeline,
  }, null, 2))

  // 6) verify
  const info = probe(outputVideo)
  const stream = info.streams[0]
  const expectedFrames = segments.reduce((sum, segment) => sum + segment.frames, 0)
  console.log(`[verify] ${path.relative(process.cwd(), outputVideo)}: ${stream.width}x${stream.height}, ${stream.nb_frames} frames, ${Number(info.format.duration).toFixed(2)}s, ${(Number(info.format.size) / 1024 / 1024).toFixed(1)} MB`)
  if (Number(stream.nb_frames) !== expectedFrames) {
    throw new Error(`frame count mismatch: expected ${expectedFrames}, got ${stream.nb_frames}`)
  }
  for (const step of config.steps) {
    const item = timeline.find((entry) => entry.id === step.id)
    if (item.duration < MIN_SECONDS || item.duration > MAX_SECONDS) {
      throw new Error(`rendered clip ${step.id} is ${item.duration}s, outside ${MIN_SECONDS}-${MAX_SECONDS}s`)
    }
  }
  console.log(`[done] intro ${config.intro.duration}s + ${config.steps.length} clips ${timeline.reduce((sum, item) => sum + item.duration, 0).toFixed(1)}s + outro ${outroDuration}s = ${totalDuration.toFixed(1)}s`)
  console.log(`[done] subtitles: ${path.relative(process.cwd(), outputSrt)}`)
}

main().catch((error) => {
  console.error('[render failed]', error)
  process.exit(1)
})
