import { useVisualTheme, themeAsset, sceneDefaults } from '../../themes/visual-theme';
import { Img, interpolate, useCurrentFrame, Easing } from 'remotion';
import { PageCam, CamKey } from './PageCam';
import layout from '../live-layout.json';

const PAGE_H = layout['purchase-filled'].pageH;
const DONE_H = layout['purchase-done'].pageH;
const EMPTY_TABLE = layout['purchase-empty'].boxes.table[0];
const DONE_TABLE = layout['purchase-done'].boxes.table[0];
const ROW = layout['purchase-done'].boxes.rows[0];
const VIN_INPUT = layout['purchase-filled'].boxes.inputs[0];

export const SCENE_FLYIN_DEFAULTS = {
  accent: '#409eff',
};
type SceneFlyInProps = Partial<typeof SCENE_FLYIN_DEFAULTS>;

const CAM_KEYS: CamKey[] = [
  { frame: 0, cx: 1000, cy: 330, zoom: 1.42, rotX: 12, rotY: -8, rotZ: 2.5, persp: 1500 },
  { frame: 34, cx: 1000, cy: 350, zoom: 1.3, rotX: 6, rotY: 8, rotZ: -1, persp: 1500 },
  { frame: 62, cx: 1000, cy: 516, zoom: 1.06, rotX: 0, rotY: 0, rotZ: 0, persp: 1300 },
  { frame: 112, cx: 1000, cy: 522, zoom: 1.04, rotX: 0, rotY: 0, rotZ: 0, persp: 1300 },
  { frame: 126, cx: 1000, cy: 522, zoom: 1.05, rotX: 0, rotY: 0, rotZ: 0, persp: 1300 },
  { frame: 160, cx: 1000, cy: 522, zoom: 1.05, rotX: 0, rotY: 0, rotZ: 0, persp: 1300 },
  { frame: 172, cx: 1060, cy: 520, zoom: 1.12, rotX: 0, rotY: 0, rotZ: 0, persp: 1300 },
  { frame: 190, cx: 1050, cy: 330, zoom: 1.8, rotX: 0, rotY: 0, rotZ: 0, persp: 1300 },
];

export const SceneFlyIn: React.FC<SceneFlyInProps> = (props) => {
  const theme = useVisualTheme();
  const asset = (src: string) => themeAsset(theme, src);
  const { accent } = { ...sceneDefaults(theme, 'table', SCENE_FLYIN_DEFAULTS), ...props };
  const frame = useCurrentFrame();

  const vinIn = interpolate(frame, [8, 20], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const vinOut = interpolate(frame, [118, 128], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const resultIn = interpolate(frame, [120, 140], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.2, 0.9, 0.25, 1),
  });
  const resultOpacity = interpolate(frame, [120, 126], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const patchIn = interpolate(frame, [118, 122], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const rowIn = interpolate(frame, [136, 150], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.25, 0, 0.2, 1),
  });

  return (
    <PageCam src="textures/live/purchase-filled-full.png" pageH={PAGE_H} keys={CAM_KEYS} ease={Easing.bezier(0.33, 0, 0.15, 1)}>
      <div
        style={{
          position: 'absolute',
          left: EMPTY_TABLE.x,
          top: EMPTY_TABLE.y,
          width: EMPTY_TABLE.w,
          height: EMPTY_TABLE.h,
          background: '#f4f7fb',
          opacity: patchIn,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: VIN_INPUT.x - 4,
          top: VIN_INPUT.y - 4,
          width: VIN_INPUT.w + 8,
          height: VIN_INPUT.h + 8,
          boxSizing: 'border-box',
          borderRadius: 6,
          border: `2px solid ${accent}`,
          boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.12), 0 0 22px rgba(${theme.accentRgb}, 0.24)`,
          opacity: vinIn * vinOut,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: DONE_TABLE.x,
          top: DONE_TABLE.y,
          width: DONE_TABLE.w,
          height: DONE_TABLE.h,
          overflow: 'hidden',
          opacity: resultOpacity,
          transform: `translateY(${(1 - resultIn) * 18}px)`,
          background: '#f4f7fb',
          borderRadius: 8,
          pointerEvents: 'none',
        }}
      >
        <Img
          src={asset('textures/live/purchase-done-full.png')}
          style={{ position: 'absolute', left: -DONE_TABLE.x, top: -DONE_TABLE.y, width: 1920, height: DONE_H }}
        />
      </div>
      <div
        style={{
          position: 'absolute',
          left: ROW.x,
          top: ROW.y,
          width: ROW.w,
          height: ROW.h,
          boxSizing: 'border-box',
          borderRadius: 7,
          border: `2px solid ${accent}`,
          background: `rgba(${theme.accentRgb}, 0.045)`,
          boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.12)`,
          opacity: rowIn,
          pointerEvents: 'none',
        }}
      />
    </PageCam>
  );
};
