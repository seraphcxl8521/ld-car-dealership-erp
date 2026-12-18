import { useVisualTheme, themePaint, themeAsset } from '../themes/visual-theme';
import { AbsoluteFill, Audio, Sequence } from 'remotion';
import { SceneOpen } from './live/SceneOpen';
import { SceneFlyIn } from './live/SceneFlyIn';
import { SceneDetail } from './live/SceneDetail';
import { ScenePapers } from './live/ScenePapers';
import { SceneWbr } from './live/SceneWbr';
import { PaperTitleCard } from './PaperTitleCard';
import { SceneOutroLive } from './live/SceneOutroLive';
import { FlashCut } from './FlashCut';
import { Caption } from './Caption';

// ~50s @ 30fps. Same ten-shot grammar as Ink Press, re-skinned to the ER
// demo: brand open, four guiding title cards, then a group-photo outro.
export const AIFL_SHOTS = {
  morning: { from: 0, duration: 220 },
  card1: { from: 220, duration: 55 },
  table: { from: 275, duration: 190 },
  macro: { from: 465, duration: 100 },
  card2: { from: 565, duration: 55 },
  chart: { from: 620, duration: 105 },
  cardWbr: { from: 725, duration: 68 },
  wbr: { from: 793, duration: 92 },
  card3: { from: 885, duration: 55 },
  store1: { from: 940, duration: 145 },
  store2: { from: 1085, duration: 105 },
  cardStore3: { from: 1190, duration: 50 },
  store3: { from: 1240, duration: 105 },
  cardClose: { from: 1345, duration: 50 },
  finale: { from: 1395, duration: 120 },
} as const; // sum = 1515

export const AIFL_TOTAL = 1515;

export const TITLE_CARDS = {
  card1: { text: '从入库到交车，*一条* 闭环。', fontSize: 104 },
  card2: { text: '线下转账，*出纳* 复核后才算实收。', fontSize: 92 },
  cardWbr: { text: 'PDI · 应收 · 责任，*交车前* 全部校验。', fontSize: 92 },
  card3: { text: '一个集团，*三个门店*，库存各自可见。', fontSize: 88 },
  cardStore3: { text: '切到 A3，*仍然* 只看到本店库存。', fontSize: 90 },
  cardClose: { text: '每个动作，都有 *责任人和状态*。', fontSize: 96 },
} as const;

export const parseWords = (text: string): { text: string; accent?: boolean }[] => {
  const segments = text.split(/(\*[^*]+\*)/g).filter(Boolean);
  const words: { text: string; accent?: boolean }[] = [];
  for (const segment of segments) {
    if (segment.startsWith('*') && segment.endsWith('*')) {
      words.push({ text: segment.slice(1, -1), accent: true });
    } else {
      for (const word of segment.split(/\s+/).filter(Boolean)) words.push({ text: word });
    }
  }
  return words;
};

export const FLASH_CUTS = [
  AIFL_SHOTS.table.from,
  AIFL_SHOTS.macro.from,
  AIFL_SHOTS.chart.from,
  AIFL_SHOTS.wbr.from,
  AIFL_SHOTS.store1.from,
  AIFL_SHOTS.store2.from,
  AIFL_SHOTS.store3.from,
  AIFL_SHOTS.finale.from,
];

export const sfxDuration = (s: { from: number; src: string }) =>
  s.src === 'keyboard.mp3' ? (s.from > 700 ? 44 : 24) : 90;

export const CAPTIONS = [
  { from: 92, duration: 44, text: 'VIN 入库 → 锁车建单 → 出纳复核 → PDI 交车' },
  { from: 318, duration: 58, text: '采购入库：录入 VIN，生成在库车辆与采购单' },
  { from: 396, duration: 52, text: '采购单已完成，车辆进入可售库存' },
  { from: 477, duration: 68, text: '订单、车辆、应收，同一个事务里同步' },
  { from: 633, duration: 72, text: '待复核队列 → 确认到账 → 订单结清' },
  { from: 800, duration: 78, text: 'PDI 合格 + 应收结清，服务端再次校验' },
  { from: 950, duration: 84, text: 'A1 旗舰店 · 在库、锁车、PDI 状态实时可见' },
  { from: 1090, duration: 82, text: 'A2 城东店 · 只看到 VIN-A2-001' },
  { from: 1245, duration: 82, text: 'A3 城西店 · 只看到 VIN-A3-001' },
  { from: 1400, duration: 72, text: '租户 B · 只看到 B1 北方店库存' },
] as const;

export const SFX: { from: number; src: string; volume: number }[] = [
  { from: 12, src: 'transition-soft.mp3', volume: 0.4 },
  { from: 78, src: 'whoosh-fast.mp3', volume: 0.45 },
  { from: 127, src: 'whoosh-big.mp3', volume: 0.5 },
  { from: 141, src: 'sparkle.mp3', volume: 0.35 },
  { from: 204, src: 'transition-snap.mp3', volume: 0.5 },
  { from: 220, src: 'swoosh-quick.mp3', volume: 0.4 },
  { from: 277, src: 'transition-soft.mp3', volume: 0.4 },
  { from: 308, src: 'whoosh-big.mp3', volume: 0.5 },
  { from: 340, src: 'whoosh-fast.mp3', volume: 0.4 },
  { from: 356, src: 'whoosh-fast.mp3', volume: 0.32 },
  { from: 284, src: 'keyboard.mp3', volume: 0.34 },
  { from: 388, src: 'whoosh-big.mp3', volume: 0.5 },
  { from: 435, src: 'whoosh-fast.mp3', volume: 0.4 },
  { from: 451, src: 'click-camera.mp3', volume: 0.6 },
  { from: 455, src: 'swoosh-quick.mp3', volume: 0.35 },
  { from: 475, src: 'transition-soft.mp3', volume: 0.45 },
  { from: 565, src: 'swoosh-quick.mp3', volume: 0.4 },
  { from: 623, src: 'transition-soft.mp3', volume: 0.45 },
  { from: 648, src: 'click-camera.mp3', volume: 0.45 },
  { from: 725, src: 'swoosh-quick.mp3', volume: 0.4 },
  { from: 795, src: 'transition-soft.mp3', volume: 0.4 },
  { from: 798, src: 'keyboard.mp3', volume: 0.34 },
  { from: 822, src: 'whoosh-fast.mp3', volume: 0.36 },
  { from: 846, src: 'pop.mp3', volume: 0.38 },
  { from: 885, src: 'swoosh-quick.mp3', volume: 0.4 },
  { from: 942, src: 'transition-soft.mp3', volume: 0.4 },
  { from: 964, src: 'whoosh-fast.mp3', volume: 0.36 },
  { from: 1028, src: 'whoosh-fast.mp3', volume: 0.3 },
  { from: 1085, src: 'transition-soft.mp3', volume: 0.38 },
  { from: 1130, src: 'whoosh-fast.mp3', volume: 0.36 },
  { from: 1190, src: 'swoosh-quick.mp3', volume: 0.34 },
  { from: 1240, src: 'transition-soft.mp3', volume: 0.38 },
  { from: 1280, src: 'whoosh-fast.mp3', volume: 0.32 },
  { from: 1345, src: 'swoosh-quick.mp3', volume: 0.34 },
  { from: 1395, src: 'transition-soft.mp3', volume: 0.38 },
  { from: 1416, src: 'riser-cine.mp3', volume: 0.5 },
  { from: 1468, src: 'impact-cine.mp3', volume: 0.5 },
  { from: 1485, src: 'sparkle.mp3', volume: 0.26 },
];

const LiveSequence: React.FC<{ shot: keyof typeof AIFL_SHOTS; children: React.ReactNode }> = ({ shot, children }) => (
  <Sequence from={AIFL_SHOTS[shot].from} durationInFrames={AIFL_SHOTS[shot].duration}>
    {children}
  </Sequence>
);

const TitleSequence: React.FC<{
  shot: keyof typeof AIFL_SHOTS;
  card: keyof typeof TITLE_CARDS;
}> = ({ shot, card }) => (
  <Sequence from={AIFL_SHOTS[shot].from} durationInFrames={AIFL_SHOTS[shot].duration}>
    <PaperTitleCard
      duration={AIFL_SHOTS[shot].duration}
      words={parseWords(TITLE_CARDS[card].text)}
      fontSize={TITLE_CARDS[card].fontSize}
    />
  </Sequence>
);

export const AiflMain: React.FC = () => {
  const theme = useVisualTheme();
  const paint = (css: string) => themePaint(theme, css);
  const asset = (src: string) => themeAsset(theme, src);

  return (
    <AbsoluteFill style={{ backgroundColor: paint('#0f1d30') }}>
      {SFX.map((s, i) => (
        <Sequence key={`sfx-${i}`} from={s.from} durationInFrames={sfxDuration(s)}>
          <Audio src={asset(`audio/${s.src}`)} volume={s.volume} />
        </Sequence>
      ))}

      <LiveSequence shot="morning"><SceneOpen /></LiveSequence>
      <TitleSequence shot="card1" card="card1" />
      <LiveSequence shot="table"><SceneFlyIn /></LiveSequence>
      <LiveSequence shot="macro"><SceneDetail /></LiveSequence>
      <TitleSequence shot="card2" card="card2" />
      <LiveSequence shot="chart"><ScenePapers /></LiveSequence>
      <TitleSequence shot="cardWbr" card="cardWbr" />
      <LiveSequence shot="wbr"><SceneWbr /></LiveSequence>
      <TitleSequence shot="card3" card="card3" />

      <LiveSequence shot="store1"><ScenePapers store="a1" /></LiveSequence>
      <LiveSequence shot="store2"><ScenePapers store="a2" /></LiveSequence>
      <TitleSequence shot="cardStore3" card="cardStore3" />
      <LiveSequence shot="store3"><SceneWbr store="a3" /></LiveSequence>
      <TitleSequence shot="cardClose" card="cardClose" />
      <LiveSequence shot="finale"><SceneOutroLive /></LiveSequence>

      {CAPTIONS.map((c) => (
        <Sequence key={c.from} from={c.from} durationInFrames={c.duration}>
          <Caption text={c.text} duration={c.duration} />
        </Sequence>
      ))}

      {FLASH_CUTS.map((cut) => (
        <Sequence key={cut} from={cut - 5} durationInFrames={10}>
          <FlashCut duration={10} />
        </Sequence>
      ))}
    </AbsoluteFill>
  );
};
