import { useVisualTheme, themeAsset, sceneDefaults } from '../../themes/visual-theme';
import { Img, interpolate, useCurrentFrame, Easing } from 'remotion';
import { PageCam, CamKey } from './PageCam';
import layout from '../live-layout.json';

export const SCENE_WBR_DEFAULTS = {
  accent: '#409eff',
};
type SceneWbrProps = Partial<typeof SCENE_WBR_DEFAULTS> & { store?: 'a2' | 'a3' };

const PAGE_H = layout['delivery-check'].pageH;
const ROWS = layout['delivery-check'].boxes.rows;
const DONE_H = layout['delivery-done'].pageH;
const DONE_CARD = layout['delivery-done'].boxes.card[0];
const STORE = {
  a2: {
    pageH: layout['store-a2'].pageH,
    row: layout['store-a2'].boxes.rows[0],
  },
  a3: {
    pageH: layout['store-a3'].pageH,
    row: layout['store-a3'].boxes.rows[0],
  },
};

const CAM: CamKey[] = [
  { frame: 0, cx: 1008, cy: 524, zoom: 1.03 },
  { frame: 75, cx: 1020, cy: 515, zoom: 1.06 },
];

export const SceneWbr: React.FC<SceneWbrProps> = (props) => {
  const theme = useVisualTheme();
  const asset = (src: string) => themeAsset(theme, src);
  const frame = useCurrentFrame();
  const { accent } = { ...sceneDefaults(theme, 'wbr', SCENE_WBR_DEFAULTS), ...props };
  const rowIn = interpolate(frame, [8, 24], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.25, 0, 0.2, 1),
  });

  if (props.store) {
    const store = STORE[props.store];
    return (
      <PageCam src={`textures/live/store-${props.store}-full.png`} pageH={store.pageH} keys={CAM} ease={Easing.bezier(0.33, 0, 0.15, 1)}>
        <div
          style={{
            position: 'absolute',
            left: store.row.x,
            top: store.row.y,
            width: store.row.w,
            height: store.row.h,
            boxSizing: 'border-box',
            borderRadius: 7,
            border: `2px solid ${accent}`,
            background: `rgba(${theme.accentRgb}, 0.045)`,
            boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.14), 0 14px 32px rgba(20, 34, 56, 0.12)`,
            opacity: rowIn,
            transform: `scale(${1.004 - 0.004 * rowIn})`,
            transformOrigin: 'center center',
            pointerEvents: 'none',
          }}
        />
        <div
          style={{
            position: 'absolute',
            left: store.row.x,
            top: store.row.y + 5,
            width: 4,
            height: store.row.h - 10,
            borderRadius: 2,
            background: accent,
            boxShadow: `0 0 16px ${accent}`,
            opacity: rowIn,
            pointerEvents: 'none',
          }}
        />
      </PageCam>
    );
  }

  const scanT = interpolate(frame, [10, 38], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.inOut(Easing.quad),
  });
  const scanOpacity = interpolate(frame, [8, 14, 34, 42], [0, 1, 1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const rowsTop = ROWS[0].y;
  const rowsBottom = ROWS[ROWS.length - 1].y + ROWS[ROWS.length - 1].h;
  const scanY = rowsTop + (rowsBottom - rowsTop) * scanT;
  const checkIn = interpolate(frame, [30, 44, 54, 62], [0, 1, 1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const done = interpolate(frame, [64, 70], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.2, 0, 0.2, 1),
  });

  return (
    <PageCam src="textures/live/delivery-check-full.png" pageH={PAGE_H} keys={CAM} ease={Easing.bezier(0.33, 0, 0.15, 1)}>
      <div
        style={{
          position: 'absolute',
          left: ROWS[0].x,
          top: rowsTop + 1,
          width: ROWS[0].w,
          height: 2,
          background: accent,
          boxShadow: `0 0 18px ${accent}`,
          opacity: scanOpacity,
          transform: `translateY(${scanY - rowsTop}px)`,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: ROWS[0].x,
          top: rowsTop,
          width: ROWS[0].w,
          height: rowsBottom - rowsTop,
          boxSizing: 'border-box',
          borderRadius: 5,
          border: `2px solid ${accent}`,
          boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.1)`,
          opacity: checkIn,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: DONE_CARD.x,
          top: DONE_CARD.y,
          width: DONE_CARD.w,
          height: DONE_CARD.h,
          background: '#f4f7fb',
          opacity: done > 0 ? 1 : 0,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: DONE_CARD.x,
          top: DONE_CARD.y,
          width: DONE_CARD.w,
          height: DONE_CARD.h,
          borderRadius: 10,
          overflow: 'hidden',
          opacity: done,
          transform: `translateY(${(1 - done) * 18}px)`,
          boxShadow: '0 18px 40px rgba(20, 34, 56, 0.16)',
          pointerEvents: 'none',
        }}
      >
        <Img
          src={asset('textures/live/delivery-done-full.png')}
          style={{ position: 'absolute', left: -DONE_CARD.x, top: -DONE_CARD.y, width: 1920, height: DONE_H }}
        />
      </div>
    </PageCam>
  );
};
