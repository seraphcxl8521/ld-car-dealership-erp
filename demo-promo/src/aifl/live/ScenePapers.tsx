import { useVisualTheme, themeAsset, sceneDefaults } from '../../themes/visual-theme';
import { Img, interpolate, useCurrentFrame, Easing } from 'remotion';
import { PageCam, CamKey } from './PageCam';
import layout from '../live-layout.json';

export const SCENE_PAPERS_DEFAULTS = {
  accent: '#409eff',
};
type ScenePapersProps = Partial<typeof SCENE_PAPERS_DEFAULTS> & { store?: 'a1' | 'a2' | 'a3' };

const QUEUE_H = layout['cashier-queue'].pageH;
const QUEUE_TABLE = layout['cashier-queue'].boxes.table[0];
const ROW = layout['cashier-queue'].boxes.rows[0];
const ACTION = layout['cashier-queue'].boxes.buttons[0];
const CONFIRMED_H = layout['cashier-confirmed'].pageH;
const CONFIRMED_TABLE = layout['cashier-confirmed'].boxes.table[0];
const STORE = {
  a1: {
    file: 'store-a1-admin-full.png',
    pageH: layout['store-a1-admin'].pageH,
    rows: layout['store-a1-admin'].boxes.rows,
  },
  a2: {
    file: 'store-a2-full.png',
    pageH: layout['store-a2'].pageH,
    rows: layout['store-a2'].boxes.rows,
  },
  a3: {
    file: 'store-a3-full.png',
    pageH: layout['store-a3'].pageH,
    rows: layout['store-a3'].boxes.rows,
  },
};

const CAM: CamKey[] = [
  { frame: 0, cx: 1008, cy: 524, zoom: 1.03 },
  { frame: 105, cx: 1020, cy: 515, zoom: 1.06 },
];

export const ScenePapers: React.FC<ScenePapersProps> = (props) => {
  const theme = useVisualTheme();
  const asset = (src: string) => themeAsset(theme, src);
  const frame = useCurrentFrame();
  const { accent } = { ...sceneDefaults(theme, 'chart', SCENE_PAPERS_DEFAULTS), ...props };

  if (props.store) {
    const store = STORE[props.store];
    return (
      <PageCam
        src={`textures/live/${store.file}`}
        pageH={store.pageH}
        keys={[
          { frame: 0, cx: 1008, cy: 524, zoom: 1.05 },
          { frame: 105, cx: 1020, cy: 535, zoom: 1.14 },
        ]}
        ease={Easing.bezier(0.33, 0, 0.15, 1)}
      >
        {store.rows.map((row, i) => {
          const t = interpolate(frame, [8 + i * 8, 22 + i * 8], [0, 1], {
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
            easing: Easing.bezier(0.25, 0, 0.2, 1),
          });
          return (
            <div key={i} style={{ position: 'absolute', inset: 0, opacity: t, pointerEvents: 'none' }}>
              <div
                style={{
                  position: 'absolute',
                  left: row.x,
                  top: row.y,
                  width: row.w,
                  height: row.h,
                  boxSizing: 'border-box',
                  borderRadius: 7,
                  border: `2px solid ${accent}`,
                  background: `rgba(${theme.accentRgb}, 0.045)`,
                  boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.14), 0 14px 32px rgba(20, 34, 56, 0.12)`,
                  transform: `scale(${1.004 - 0.004 * t})`,
                  transformOrigin: 'center center',
                }}
              />
              <div
                style={{
                  position: 'absolute',
                  left: row.x,
                  top: row.y + 5,
                  width: 4,
                  height: row.h - 10,
                  borderRadius: 2,
                  background: accent,
                  boxShadow: `0 0 16px ${accent}`,
                }}
              />
            </div>
          );
        })}
      </PageCam>
    );
  }

  const rowIn = interpolate(frame, [8, 24], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.25, 0, 0.2, 1),
  });
  const clearT = interpolate(frame, [50, 70], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.3, 0, 0.2, 1),
  });
  const actionIn = interpolate(frame, [24, 31], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const actionOut = interpolate(frame, [43, 50], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const pulse = Math.max(0, Math.sin(((frame - 24) / 8) * Math.PI));

  return (
    <PageCam src="textures/live/cashier-queue-full.png" pageH={QUEUE_H} keys={CAM} ease={Easing.bezier(0.33, 0, 0.15, 1)}>
      <div
        style={{
          position: 'absolute',
          left: ROW.x,
          top: ROW.y + 2,
          width: ROW.w,
          height: ROW.h - 4,
          boxSizing: 'border-box',
          borderRadius: 7,
          border: `2px solid ${accent}`,
          background: `rgba(${theme.accentRgb}, 0.04)`,
          boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.12)`,
          opacity: rowIn * (1 - clearT),
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: ACTION.x - 5,
          top: ACTION.y - 5,
          width: ACTION.w + 10,
          height: ACTION.h + 10,
          boxSizing: 'border-box',
          borderRadius: 7,
          border: `2px solid ${accent}`,
          boxShadow: `0 0 0 5px rgba(${theme.accentRgb}, ${0.14 + 0.1 * pulse}), 0 0 24px rgba(${theme.accentRgb}, ${0.28 + 0.2 * pulse})`,
          opacity: actionIn * actionOut,
          transform: `scale(${1 + 0.04 * pulse})`,
          transformOrigin: 'center center',
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: QUEUE_TABLE.x,
          top: QUEUE_TABLE.y,
          width: QUEUE_TABLE.w,
          height: QUEUE_TABLE.h,
          opacity: clearT,
          overflow: 'hidden',
          borderRadius: 10,
          pointerEvents: 'none',
        }}
      >
        <Img
          src={asset('textures/live/cashier-confirmed-full.png')}
          style={{ position: 'absolute', left: -CONFIRMED_TABLE.x, top: -CONFIRMED_TABLE.y, width: 1920, height: CONFIRMED_H }}
        />
      </div>
    </PageCam>
  );
};
