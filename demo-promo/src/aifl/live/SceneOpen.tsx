import { useVisualTheme, themePaint, themeAsset, sceneDefaults } from '../../themes/visual-theme';
import { AbsoluteFill, Img, interpolate, useCurrentFrame, Easing } from 'remotion';
import { AIFL_SHOTS } from '../Main';
import { PageCam, CamKey } from './PageCam';
import layout from '../live-layout.json';

export const SCENE_OPEN_DEFAULTS = {
  wordmark: 'LD CAR DEALER',
  wordmarkSize: 122,
  kicker: '4S DEALERSHIP ERP · VERTICAL SLICE',
  kickerSize: 28,
  noteLine1: '库存、订单、收款、交车',
  noteLine2: '一条链路，全部可追。',
  noteSize: 40,
  ink: '#f4f8ff',
  amber: '#8fc2ff',
  muted: '#9fb6d7',
  paper: '#0f1d30',
};
type SceneOpenProps = Partial<typeof SCENE_OPEN_DEFAULTS>;

const PAGE_H = layout.dashboard.pageH;
const FLOW = layout.dashboard.boxes.flowCard[0];
const FOCUS_X = 1052;
const FOCUS_Y = 500;

const CAM_KEYS: CamKey[] = [
  { frame: 82, cx: 960, cy: 540, zoom: 0.78, rotX: 0, rotY: 0, rotZ: 0, persp: 1200 },
  { frame: 114, cx: 960, cy: 540, zoom: 0.78, rotX: 0, rotY: 0, rotZ: 0, persp: 1200 },
  { frame: 130, cx: FOCUS_X, cy: FOCUS_Y, zoom: 1.08, rotX: 2.2, rotY: 0, rotZ: 0.6, persp: 1300 },
  { frame: 220, cx: FOCUS_X, cy: FOCUS_Y, zoom: 1.11, rotX: 2.2, rotY: 0, rotZ: 0.6, persp: 1300 },
];
const PUSH_EASE = Easing.bezier(0.35, 0, 0.2, 1);
const POP_EASE = Easing.bezier(0.2, 1.25, 0.3, 1);
const RESEAT_EASE = Easing.bezier(0.4, 0, 0.3, 1.05);

export const SceneOpen: React.FC<SceneOpenProps> = (props) => {
  const theme = useVisualTheme();
  const paint = (css: string) => themePaint(theme, css);
  const asset = (src: string) => themeAsset(theme, src);
  const SANS = theme.font;
  const MONO = 'ui-monospace, SFMono-Regular, Menlo, monospace';
  const {
    wordmark: WORDMARK, wordmarkSize, kicker: KICKER, kickerSize, noteLine1, noteLine2, noteSize,
    ink: INK, amber: AMBER, muted: INK2, paper,
  } = { ...sceneDefaults(theme, 'morning', SCENE_OPEN_DEFAULTS), ...props };
  const frame = useCurrentFrame();
  const duration = AIFL_SHOTS.morning.duration;

  const vDraw = interpolate(frame, [0, 9], [100, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.3, 0, 0.2, 1) });
  const hDraw = interpolate(frame, [8, 18], [100, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.linear });
  const crossFade = interpolate(frame, [24, 34], [1, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  const perChar = 0.72;
  const kickStart = 28;
  const kickChars = Math.floor(Math.max(0, frame - kickStart) / perChar);
  const kickDone = kickStart + KICKER.length * perChar;
  const cursorOn = (() => {
    if (frame < kickStart) return false;
    if (frame < kickDone) return true;
    if (frame > 74) return false;
    return Math.floor((frame - kickDone) / 2) % 2 === 0;
  })();

  const brandOut = interpolate(frame, [76, 83], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.4, 0, 0.5, 1) });
  const macroIn = interpolate(frame, [82, 90], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.3, 0, 0.2, 1) });

  const spotEase = Easing.bezier(0.4, 0, 0.3, 1);
  const spotX = interpolate(frame, [86, 90, 98, 104, 110, 130], [26, 26, 68, 44, 50, 50], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: spotEase });
  const spotY = interpolate(frame, [86, 90, 98, 104, 110, 130], [28, 28, 44, 58, 66, 50], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: spotEase });
  const spotOn = interpolate(frame, [84, 92], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  const poolBase = interpolate(frame, [104, 114, 130], [620, 440, 380], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.4, 0, 0.3, 1) });
  const poolPulse = interpolate(frame, [114, 118, 123], [0, 0.06, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const poolRx = poolBase * (1 + poolPulse);
  const poolRy = poolBase * 0.8 * (1 + poolPulse);
  const vignette = interpolate(frame, [104, 114, 130], [0.04, 0.12, 0.2], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  const dofStrength = interpolate(frame, [114, 130, 140, 150], [0, 6, 6, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  const rise = interpolate(frame, [130, 140], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: POP_EASE });
  const reseat = interpolate(frame, [194, 212], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: RESEAT_EASE });
  const lift = rise * (1 - reseat);
  const bob = Math.sin(((frame - 140) / 40) * Math.PI * 2) * 4 * lift;
  const z = 92 * lift + bob;
  const landed = frame >= 212;
  const press = interpolate(frame, [208, 211, 212], [1, 0.997, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const shadow = paint(`0 ${8 * lift}px ${10 + 12 * lift}px rgba(20,40,70,${0.24 * lift}), 0 ${40 * lift}px ${80 * lift}px rgba(20,40,70,${0.26 * lift})`);
  const slotVis = Math.min(1, rise * 2) * (1 - reseat);
  const landPulse = interpolate(frame, [208, 212, 216], [0, 1, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const slotEdge = Math.min(1, 0.4 * (1 - reseat)) + landPulse * 0.6;
  const beam1Prog = interpolate(frame, [142, 156], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.linear });
  const beam1On = frame >= 141 && frame <= 157;
  const beam2Prog = interpolate(frame, [162, 182], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.4, 0, 0.4, 1) });
  const beam2On = frame >= 161 && frame <= 183;
  const hiresIn = interpolate(frame, [114, 120], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const outT = interpolate(frame, [duration - 5, duration], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.5, 0, 0.6, 1) });
  const bw = FLOW.w + 6;
  const bh = FLOW.h + 6;
  const brandBg = theme.id === 'ink-press'
    ? undefined
    : `radial-gradient(900px 580px at 50% 44%, rgba(${theme.accentRgb}, 0.2), transparent 72%), linear-gradient(180deg, rgba(${theme.lightRgb}, 0.44), rgba(${theme.pageRgb}, 0) 48%)`;

  return (
    <AbsoluteFill style={{ backgroundColor: paper, backgroundImage: brandBg, opacity: 1 - outT }}>
      <AbsoluteFill style={{ opacity: frame >= 84 ? macroIn : 0 }}>
        <PageCam src="textures/live/dashboard-full.png" pageH={PAGE_H} keys={CAM_KEYS} ease={PUSH_EASE} dof={{ focusY: 230, strength: dofStrength }}>
          <div style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 8, background: 'rgba(159,199,255,0.85)', filter: 'blur(6px)', opacity: 0.5 * Math.min(1, lift + Math.max(0, (frame - 114) / 16)), pointerEvents: 'none' }} />
          <div style={{ transformStyle: 'preserve-3d' }}>
            {slotVis > 0.02 ? (
              <div style={{ position: 'absolute', left: FLOW.x - 2, top: FLOW.y - 2, width: FLOW.w + 4, height: FLOW.h + 4, background: paint('#f4f8ff'), borderRadius: 10, boxShadow: paint(`inset 0 0 26px rgba(64,158,255,${0.1 * slotEdge})`), opacity: slotVis }}>
                <div style={{ position: 'absolute', inset: 0, borderRadius: 10, border: `1.5px solid ${AMBER}`, opacity: slotEdge, pointerEvents: 'none' }} />
              </div>
            ) : null}
            <div style={{ position: 'absolute', left: FLOW.x, top: FLOW.y, width: FLOW.w, height: FLOW.h, transform: `translateZ(${z}px) scale(${press})`, transformOrigin: 'center center', transformStyle: 'preserve-3d' }}>
              <div style={{ position: 'absolute', inset: 0, borderRadius: 10, overflow: 'hidden', boxShadow: landed ? 'none' : shadow }}>
                <Img src={asset('textures/live/dashboard-main.png')} style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', display: 'block' }} />
                <Img src={asset('textures/live/dashboard-main.png')} style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', display: 'block', opacity: hiresIn }} />
                <div style={{ position: 'absolute', inset: 0, background: paint('linear-gradient(160deg, rgba(255,255,255,0.35), transparent 42%)'), opacity: lift, pointerEvents: 'none' }} />
              </div>
              <div style={{ position: 'absolute', inset: 0, borderRadius: 10, boxShadow: paint(`inset 0 0 0 1px rgba(255,255,255,${0.7 * lift})`), pointerEvents: 'none' }} />
              {(beam1On || beam2On) && lift > 0.4 ? (
                <svg width={bw} height={bh} viewBox={`0 0 ${bw} ${bh}`} style={{ position: 'absolute', left: -3, top: -3, overflow: 'visible', pointerEvents: 'none', opacity: beam1On ? 1 : 0.62, filter: paint(`drop-shadow(0 0 6px ${AMBER}) drop-shadow(0 0 18px rgba(210,232,255,0.55))`) }}>
                  <rect x={2} y={2} width={bw - 4} height={bh - 4} rx={10} fill="none" stroke={AMBER} strokeWidth={beam1On ? 5 : 3.5} strokeLinecap="round" pathLength={1} strokeDasharray="0.14 1" strokeDashoffset={-(beam1On ? beam1Prog : beam2Prog)} />
                  <rect x={2} y={2} width={bw - 4} height={bh - 4} rx={10} fill="none" stroke="rgba(238,247,255,0.98)" strokeWidth={beam1On ? 2.5 : 1.75} strokeLinecap="round" pathLength={1} strokeDasharray="0.14 1" strokeDashoffset={-(beam1On ? beam1Prog : beam2Prog)} />
                </svg>
              ) : null}
            </div>
          </div>
        </PageCam>
      </AbsoluteFill>

      <AbsoluteFill style={{ opacity: 1 - brandOut, transform: `translateY(${-40 * brandOut}px) scale(${1 - 0.12 * brandOut})`, justifyContent: 'center', alignItems: 'center', pointerEvents: 'none' }}>
        <div style={{ position: 'absolute', width: 760, height: 3, display: 'grid', placeItems: 'center', opacity: crossFade }}>
          <div style={{ width: 240, height: 2, background: AMBER, transform: 'scaleX(1)', opacity: 0.75 }} />
        </div>
        <div style={{ fontFamily: SANS, fontSize: wordmarkSize, fontWeight: 750, letterSpacing: '-0.03em', color: INK, textShadow: theme.id === 'ink-press' ? undefined : '0 18px 54px rgba(4, 11, 22, 0.4)', display: 'flex', gap: '0.02em', flexWrap: 'wrap', justifyContent: 'center' }}>
          {WORDMARK.split('').map((ch, i) => {
            const t = interpolate(frame, [2 + i * 1.6, 12 + i * 1.6], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.2, 0.8, 0.3, 1) });
            return <span key={i} style={{ opacity: t, transform: `translateY(${(1 - t) * 18}px)`, display: 'inline-block' }}>{ch === ' ' ? '\u00A0' : ch}</span>;
          })}
        </div>
        <div style={{ marginTop: 20, fontFamily: MONO, fontSize: kickerSize, letterSpacing: '0.16em', color: INK2, opacity: 0.9 }}>
          {KICKER.slice(0, kickChars)}
          <span style={{ opacity: cursorOn ? 1 : 0, color: AMBER }}>▍</span>
        </div>
        <div style={{ position: 'absolute', right: 250, top: 310, textAlign: 'right', fontFamily: SANS, fontSize: noteSize, lineHeight: 1.45, color: INK2, opacity: crossFade }}>
          {noteLine1}<br /><span style={{ color: AMBER, fontWeight: 600, fontStyle: theme.id === 'ink-press' ? 'italic' : 'normal' }}>{noteLine2}</span>
        </div>
      </AbsoluteFill>

      {/* roving spotlight + lock dim */}
      {frame >= 84 ? (
        <AbsoluteFill style={{ pointerEvents: 'none' }}>
          <div style={{ position: 'absolute', left: `${spotX}%`, top: `${spotY}%`, width: poolRx * 2, height: poolRy * 2, transform: 'translate(-50%, -50%)', borderRadius: '50%', background: paint('radial-gradient(ellipse, rgba(86,150,232,0.38), rgba(40,95,165,0.12) 45%, transparent 72%)'), filter: 'blur(18px)', opacity: spotOn }} />
          <div style={{ position: 'absolute', inset: 0, background: `radial-gradient(circle at 50% 50%, rgba(7,16,29,${vignette * 0.5}), rgba(7,16,29,${vignette}) 72%)`, mixBlendMode: 'multiply' }} />
        </AbsoluteFill>
      ) : null}
    </AbsoluteFill>
  );
};
