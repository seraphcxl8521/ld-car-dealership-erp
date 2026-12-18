// Workbench manifest — how the film decomposes into editable clips.
//
// The shotcraft workbench (../../workbench, `node scripts/open.mjs <this project>`)
// reads `WORKBENCH` and rebuilds the film as tracks: shots / transitions / captions
// / SFX, each unit exactly where its <Sequence> sits in aifl/Main.tsx. Every table here is
// imported from Main.tsx, so editing the timeline there moves the workbench too —
// there is no second copy of the timing to drift.
//
// Editable properties per unit come from `schema` (text / colour / number / select /
// boolean fields; see workbench/src/cards/types.ts PropField). Each scene exports its
// `*_DEFAULTS` (copy, sizes, palette) and reads them as props with defaults, so the
// schema defaults below are the same object the scene renders with — the inspector
// shows exactly what is on screen, and an untouched import renders the original film.
// Motion timing (cues, eases, camera keys) is deliberately NOT exposed.
import { createElement, type FC } from 'react';
import { withThemes } from './themes/manifest';
import {
  AIFL_SHOTS, AIFL_TOTAL, AiflMain, CAPTIONS, FLASH_CUTS, SFX, TITLE_CARDS, parseWords, sfxDuration,
} from './aifl/Main';
import { SceneOpen, SCENE_OPEN_DEFAULTS } from './aifl/live/SceneOpen';
import { SceneFlyIn, SCENE_FLYIN_DEFAULTS } from './aifl/live/SceneFlyIn';
import { SceneDetail, SCENE_DETAIL_DEFAULTS } from './aifl/live/SceneDetail';
import { ScenePapers, SCENE_PAPERS_DEFAULTS } from './aifl/live/ScenePapers';
import { SceneWbr, SCENE_WBR_DEFAULTS } from './aifl/live/SceneWbr';
import { SceneOutroLive, SCENE_OUTRO_DEFAULTS } from './aifl/live/SceneOutroLive';
import { PaperTitleCard, TITLE_CARD_DEFAULTS } from './aifl/PaperTitleCard';
import { Caption, CAPTION_DEFAULTS } from './aifl/Caption';
import { FlashCut } from './aifl/FlashCut';

// —— schema field helpers (plain data; shape = workbench PropField) ——
type Field = Record<string, unknown> & { type: string; key: string; label: string; default: unknown };
const text = (key: string, label: string, def: string): Field => ({ type: 'text', key, label, default: def });
const textarea = (key: string, label: string, def: string): Field => ({ type: 'textarea', key, label, default: def });
const color = (key: string, label: string, def: string): Field => ({ type: 'color', key, label, default: def });
const size = (key: string, label: string, def: number, min: number, max: number): Field => ({
  type: 'slider', key, label, default: def, min, max, step: 1, unit: 'px',
});

// —— adapters: prop-driven wrappers so the workbench can edit copy without touching the scenes ——
type TitleProps = Partial<typeof TITLE_CARD_DEFAULTS> & { text?: string; sub?: string; subDigits?: string; duration?: number };
export const TitleCardUnit: FC<TitleProps> = ({ text = '', sub = '', subDigits = '', duration = 55, ...style }) =>
  createElement(PaperTitleCard, {
    duration,
    words: parseWords(text),
    sub: sub || undefined,
    subDigits: subDigits || undefined,
    ...style,
  });
TitleCardUnit.displayName = 'PaperTitleCard';

type CaptionProps = Partial<typeof CAPTION_DEFAULTS> & { text?: string; bottom?: number; duration?: number };
export const CaptionUnit: FC<CaptionProps> = ({ text = '', bottom = 72, duration = 40, ...style }) =>
  createElement(Caption, { text, bottom, duration, ...style });
CaptionUnit.displayName = 'Caption';

export const FlashUnit: FC<{ duration?: number }> = ({ duration = 10 }) => createElement(FlashCut, { duration });
FlashUnit.displayName = 'FlashCut';

// —— schemas: one per parametrized component; defaults come straight from the *_DEFAULTS objects ——
const D = {
  open: SCENE_OPEN_DEFAULTS,
  flyin: SCENE_FLYIN_DEFAULTS,
  detail: SCENE_DETAIL_DEFAULTS,
  papers: SCENE_PAPERS_DEFAULTS,
  wbr: SCENE_WBR_DEFAULTS,
  outro: SCENE_OUTRO_DEFAULTS,
  title: TITLE_CARD_DEFAULTS,
  caption: CAPTION_DEFAULTS,
};

const SCHEMAS = {
  open: [
    text('wordmark', '字标', D.open.wordmark),
    size('wordmarkSize', '字标字号', D.open.wordmarkSize, 60, 200),
    text('kicker', '眉题（打字机）', D.open.kicker),
    size('kickerSize', '眉题字号', D.open.kickerSize, 14, 48),
    text('noteLine1', '悬浮批注 · 上行', D.open.noteLine1),
    text('noteLine2', '悬浮批注 · 下行（斜体+高亮）', D.open.noteLine2),
    size('noteSize', '批注字号', D.open.noteSize, 20, 64),
    color('ink', '墨色', D.open.ink),
    color('amber', '琥珀强调色', D.open.amber),
    color('muted', '灰墨（眉题）', D.open.muted),
    color('paper', '纸底', D.open.paper),
  ],
  flyin: [color('accent', '强调色（焦点 / 行高亮）', D.flyin.accent)],
  detail: [color('accent', '嵌入接缝色', D.detail.accent)],
  papers: [color('accent', '强调色（行高亮 / 确认框）', D.papers.accent)],
  wbr: [color('accent', '强调色（校验扫描 / 行高亮）', D.wbr.accent)],
  outro: [
    text('wordmark', '字标', D.outro.wordmark),
    size('wordmarkSize', '字标字号', D.outro.wordmarkSize, 60, 220),
    text('tagline', '副标', D.outro.tagline),
    size('taglineSize', '副标字号', D.outro.taglineSize, 14, 48),
    color('ink', '墨色', D.outro.ink),
    color('amber', '琥珀强调色', D.outro.amber),
    color('muted', '灰墨', D.outro.muted),
  ],
  title: [
    textarea('text', '文案（*词* = 琥珀强调）', ''),
    text('sub', '副标（等宽小字）', ''),
    text('subDigits', '副标滚动数字', ''),
    size('fontSize', '字号', D.title.fontSize, 60, 160),
    color('ink', '墨色', D.title.ink),
    color('accent', '强调色', D.title.accent),
    color('muted', '副标灰墨', D.title.muted),
    color('paper', '纸底', D.title.paper),
  ],
  caption: [
    text('text', '解说文案', ''),
    { type: 'slider', key: 'bottom', label: '底距', default: 72, min: 20, max: 400, step: 2, unit: 'px' } as Field,
    size('fontSize', '字号', D.caption.fontSize, 14, 48),
    color('color', '文字色', D.caption.color),
    color('accent', '方点色', D.caption.accent),
  ],
};

type ShotKey = keyof typeof AIFL_SHOTS;
const scene = <T extends Record<string, unknown>>(
  key: ShotKey, label: string, component: FC<Partial<T>>, defaults: T, schema: Field[],
  extraProps: Record<string, unknown> = {},
) => ({
  id: key,
  label,
  from: AIFL_SHOTS[key].from,
  duration: AIFL_SHOTS[key].duration,
  component: component as FC<Record<string, unknown>>,
  props: { ...defaults, ...extraProps },
  schema,
});
const title = (key: keyof typeof TITLE_CARDS, label: string) => {
  const t = TITLE_CARDS[key] as { text: string; fontSize?: number; sub?: string; subDigits?: string };
  return {
    id: key,
    label,
    from: AIFL_SHOTS[key].from,
    duration: AIFL_SHOTS[key].duration,
    component: TitleCardUnit as FC<Record<string, unknown>>,
    props: { text: t.text, sub: t.sub ?? '', subDigits: t.subDigits ?? '', ...D.title, fontSize: t.fontSize ?? D.title.fontSize },
    schema: SCHEMAS.title,
    durationProp: 'duration',
    cardId: 'title-card',
    cardName: '字卡 · Ink Press',
    accent: '#b5651d',
  };
};

const PAPER_WORKBENCH = {
  name: 'LD Car Dealer · ERP promo',
  fps: 30,
  width: 1920,
  height: 1080,
  total: AIFL_TOTAL,
  background: '#0f1d30',
  shots: [
    scene('morning', 'S1 品牌开场 → 工作台卡控', SceneOpen, D.open, SCHEMAS.open),
    title('card1', '字卡① 一条闭环'),
    scene('table', 'S2 采购入库 → 采购单落位', SceneFlyIn, D.flyin, SCHEMAS.flyin),
    scene('macro', 'S3 订单详情 · 状态与应收', SceneDetail, D.detail, SCHEMAS.detail),
    title('card2', '字卡② 出纳复核'),
    scene('chart', 'S4 出纳复核 → 确认到账', ScenePapers, D.papers, SCHEMAS.papers),
    title('cardWbr', '字卡③ 交车校验'),
    scene('wbr', 'S5 交车前检查 → 交车完成', SceneWbr, D.wbr, SCHEMAS.wbr),
    title('card3', '字卡④ 集团多门店'),
    scene('store1', 'S6 A1 旗舰店库存', ScenePapers, D.papers, SCHEMAS.papers, { store: 'a1' }),
    scene('store2', 'S7 A2 门店库存隔离', ScenePapers, D.papers, SCHEMAS.papers, { store: 'a2' }),
    title('cardStore3', '字卡⑤ A3 门店库存'),
    scene('store3', 'S8 A3 门店库存隔离', SceneWbr, D.wbr, SCHEMAS.wbr, { store: 'a3' }),
    title('cardClose', '字卡⑥ 责任人与状态'),
    scene('finale', 'S9 真实页面合影 → 品牌收尾', SceneOutroLive, D.outro, SCHEMAS.outro),
  ],
  transitions: FLASH_CUTS.map((cut, i) => ({
    id: `flash-${i + 1}`,
    label: `闪白 @${cut}f`,
    from: cut - 5,
    duration: 10,
    component: FlashUnit as FC<Record<string, unknown>>,
    durationProp: 'duration',
    cardId: 'flash-cut',
    cardName: '暖白闪转场',
  })),
  captions: CAPTIONS.map((c, i) => ({
    id: `caption-${i + 1}`,
    label: c.text,
    from: c.from,
    duration: c.duration,
    component: CaptionUnit as FC<Record<string, unknown>>,
    props: { text: c.text, ...D.caption },
    schema: SCHEMAS.caption,
    durationProp: 'duration',
    cardId: 'caption',
    cardName: '解说字幕条',
  })),
  sfx: SFX.map((s) => ({
    from: s.from,
    duration: sfxDuration(s),
    src: `audio/${s.src}`,
    volume: s.volume,
  })),
  // z-order of the overlay layers, top → bottom (flash cuts sit above the captions in Main.tsx)
  order: ['transitions', 'captions', 'overlays'] as const,
  // the untouched film, registered in the workbench Studio as `ProjOriginal` for frame-by-frame comparison
  original: AiflMain as FC<Record<string, unknown>>,
};
export const WORKBENCH = withThemes(PAPER_WORKBENCH);
