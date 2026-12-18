import { useVisualTheme, themePaint, themeAsset, sceneDefaults } from '../../themes/visual-theme';
import { AbsoluteFill, Img, interpolate, useCurrentFrame, Easing } from 'remotion';
import { AIFL_SHOTS } from '../Main';
import { PageCam } from './PageCam';
import layout from '../live-layout.json';

export const SCENE_OUTRO_DEFAULTS = {
  wordmark: 'LD CAR DEALER',
  wordmarkSize: 140,
  tagline: '库存 · 订单 · 收款 · 交车 · 全部可追',
  taglineSize: 26,
  ink: '#f4f8ff',
  amber: '#8fc2ff',
  muted: '#9fb6d7',
};
type SceneOutroProps = Partial<typeof SCENE_OUTRO_DEFAULTS>;

const PAGE_H = layout['tenant-b'].pageH;
const FLY_EASE = Easing.bezier(0.34, 1.4, 0.44, 1);
const CRANE_EASE = Easing.bezier(0.3, 0, 0.2, 1);

type FlyEl = {
  key: string;
  file: string;
  crop: { x: number; y: number; w: number; h: number };
  pageH: number;
  cx: number;
  cy: number;
  scale: number;
  rot: number;
  dx: number;
  dy: number;
  cue: number;
};

const ELS: FlyEl[] = [
  { key: 'dashboard', file: 'dashboard-full.png', crop: layout.dashboard.boxes.flowCard[0], pageH: layout.dashboard.pageH, cx: 360, cy: 130, scale: 0.32, rot: -2.5, dx: -360, dy: -160, cue: 4 },
  { key: 'purchase', file: 'purchase-done-full.png', crop: layout['purchase-done'].boxes.table[0], pageH: layout['purchase-done'].pageH, cx: 1550, cy: 130, scale: 0.32, rot: 2.5, dx: 360, dy: -160, cue: 8 },
  { key: 'order', file: 'order-detail-full.png', crop: layout['order-detail'].boxes.orderCard[0], pageH: layout['order-detail'].pageH, cx: 260, cy: 320, scale: 0.41, rot: -3, dx: -420, dy: -100, cue: 12 },
  { key: 'delivery', file: 'delivery-done-full.png', crop: layout['delivery-done'].boxes.card[0], pageH: layout['delivery-done'].pageH, cx: 1630, cy: 310, scale: 0.31, rot: 2.5, dx: 420, dy: -80, cue: 16 },
  { key: 'cashier', file: 'cashier-confirmed-full.png', crop: layout['cashier-queue'].boxes.table[0], pageH: layout['cashier-queue'].pageH, cx: 360, cy: 745, scale: 0.41, rot: 2.5, dx: -340, dy: 220, cue: 20 },
  { key: 'tenantB', file: 'tenant-b-full.png', crop: layout['tenant-b'].boxes.table[0], pageH: layout['tenant-b'].pageH, cx: 1560, cy: 745, scale: 0.41, rot: -2.5, dx: 340, dy: 220, cue: 24 },
];

export const SceneOutroLive: React.FC<SceneOutroProps> = (props) => {
  const theme = useVisualTheme();
  const paint = (css: string) => themePaint(theme, css);
  const asset = (src: string) => themeAsset(theme, src);
  const SANS = theme.font;
  const MONO = 'ui-monospace, SFMono-Regular, Menlo, monospace';
  const { wordmark, wordmarkSize, tagline, taglineSize, ink, amber, muted } = { ...sceneDefaults(theme, 'outro', SCENE_OUTRO_DEFAULTS), ...props };
  const frame = useCurrentFrame();
  const duration = AIFL_SHOTS.finale.duration;
  const fadeOut = interpolate(frame, [duration - 12, duration], [1, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const craneT = interpolate(frame, [0, 40], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: CRANE_EASE });
  const pushT = interpolate(frame, [40, duration], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const camScale = 1.06 - 0.06 * craneT + 0.035 * pushT;
  const camTilt = 3.5 * (1 - craneT);
  const recede = interpolate(frame, [42, 50], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const stageLight = interpolate(frame, [42, 50, 58], [0, 0.55, 0.3], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const sweepX = interpolate(frame, [2, 14], [-700, 2020], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.4, 0, 0.6, 1) });
  const sweepOpacity = interpolate(frame, [2, 5, 11, 14], [0, 0.12, 0.12, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const wordIn = interpolate(frame, [46, 54], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  return (
    <AbsoluteFill style={{ backgroundColor: paint('#0b1728'), opacity: fadeOut }}>
      <AbsoluteFill style={{ opacity: 0.3, transform: `perspective(1400px) rotateX(${camTilt}deg) scale(${camScale})`, transformOrigin: '50% 45%' }}>
        <PageCam src="textures/live/tenant-b-full.png" pageH={PAGE_H} keys={[{ frame: 0, cx: 960, cy: 500, zoom: 0.82 }]} blur={interpolate(frame, [0, 24], [0, 10], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.4, 0, 0.4, 1) })} saturate={0.85} />
      </AbsoluteFill>
      <AbsoluteFill style={{ background: 'radial-gradient(1300px 820px at 50% 48%, rgba(10, 24, 44, 0.42), rgba(7, 15, 28, 0.84) 68%, rgba(5, 11, 21, 0.96))', pointerEvents: 'none' }} />
      <AbsoluteFill style={{ background: `radial-gradient(620px 420px at 24% 28%, rgba(${theme.accentRgb}, 0.14), transparent 72%), radial-gradient(620px 420px at 78% 76%, rgba(${theme.accentRgb}, 0.12), transparent 72%)`, pointerEvents: 'none' }} />
      <AbsoluteFill style={{ pointerEvents: 'none' }}>
        {ELS.map((el) => {
          if (frame < el.cue) return null;
          const t = interpolate(frame, [el.cue, el.cue + 12], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: FLY_EASE });
          const opacity = interpolate(frame, [el.cue, el.cue + 3], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
          const x = el.dx * (1 - t);
          const y = el.dy * (1 - t);
          const rot = el.rot * (2 - t);
          const settle = 1.12 - 0.12 * t;
          const air = Math.max(0, 1 - t);
          const box = {
            left: el.cx - (el.crop.w * el.scale) / 2 + x,
            top: el.cy - (el.crop.h * el.scale) / 2 + y,
            width: el.crop.w * el.scale,
            height: el.crop.h * el.scale,
            transform: `rotate(${rot}deg) scale(${settle})`,
          };
          return (
            <div key={el.key} style={{ position: 'absolute', ...box, transformOrigin: 'center center', borderRadius: 10, overflow: 'hidden', opacity: opacity * (1 - 0.12 * recede), boxShadow: air > 0.01 ? paint(`0 ${10 + 26 * air}px ${24 + 46 * air}px rgba(0,0,0,${0.18 + 0.12 * air})`) : paint('0 10px 24px rgba(0,0,0,0.2)') }}>
              <div style={{ position: 'absolute', left: -(el.crop.x * el.scale), top: -(el.crop.y * el.scale), width: 1920 * el.scale, height: el.pageH * el.scale }}>
                <Img src={asset(`textures/live/${el.file}`)} style={{ width: '100%', height: '100%' }} />
              </div>
              <div style={{ position: 'absolute', inset: 0, boxShadow: paint('inset 0 0 0 1px rgba(255,255,255,0.25)'), borderRadius: 10 }} />
            </div>
          );
        })}
      </AbsoluteFill>

      {sweepOpacity > 0 ? (
        <AbsoluteFill style={{ pointerEvents: 'none', mixBlendMode: 'overlay' }}>
          <div style={{ position: 'absolute', top: 0, bottom: 0, left: sweepX - 300, width: 600, background: paint('linear-gradient(90deg, rgba(184,217,255,0), rgba(184,217,255,1) 50%, rgba(184,217,255,0))'), opacity: sweepOpacity }} />
        </AbsoluteFill>
      ) : null}

      {stageLight > 0 ? (
        <AbsoluteFill style={{ pointerEvents: 'none', background: paint('radial-gradient(700px 360px at 960px 470px, rgba(128,181,255,0.55), rgba(128,181,255,0.18) 55%, rgba(128,181,255,0) 75%)'), opacity: stageLight }} />
      ) : null}

      {/* center wordmark settles on top of the assembled evidence */}
      <AbsoluteFill style={{ justifyContent: 'center', alignItems: 'center', pointerEvents: 'none' }}>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', transform: `translateY(${14 * (1 - wordIn)}px)` }}>
          <div style={{ display: 'flex', gap: '0.02em', fontFamily: SANS, fontWeight: 750, fontSize: wordmarkSize, letterSpacing: '-0.03em', color: ink, textShadow: '0 20px 56px rgba(3, 9, 18, 0.48)', opacity: wordIn }}>
            {wordmark.split('').map((ch, i) => {
              const t = interpolate(frame, [46 + i * 0.9, 54 + i * 0.9], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp', easing: Easing.bezier(0.2, 0.75, 0.3, 1) });
              return <span key={i} style={{ display: 'inline-block', opacity: t, transform: `translateY(${(1 - t) * 16}px)` }}>{ch === ' ' ? '\u00A0' : ch}</span>;
            })}
          </div>
          <div style={{ marginTop: 22, height: 5, width: interpolate(frame, [58, 70], [0, 230], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }), background: amber, borderRadius: 3, boxShadow: paint('0 0 18px rgba(143,194,255,0.7)') }} />
          <div style={{ marginTop: 24, fontFamily: MONO, fontSize: taglineSize, letterSpacing: '0.14em', color: muted, opacity: interpolate(frame, [68, 80], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }) }}>{tagline}</div>
          <div style={{ marginTop: 14, fontFamily: MONO, fontSize: 20, letterSpacing: '0.14em', color: amber, opacity: interpolate(frame, [78, 90], [0, 0.82], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }) }}>TENANT B · B1 北方店 · 只读自己的库存</div>
        </div>
      </AbsoluteFill>
    </AbsoluteFill>
  );
};
