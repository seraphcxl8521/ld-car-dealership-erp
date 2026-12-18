import { useVisualTheme, sceneDefaults } from '../../themes/visual-theme';
import { interpolate, useCurrentFrame, Easing } from 'remotion';
import { PageCam, CamKey } from './PageCam';
import layout from '../live-layout.json';

const PAGE_H = layout['order-detail'].pageH;
const ORDER = layout['order-detail'].boxes.orderCard[0];
const RECEIVABLE = layout['order-detail'].boxes.receivableCard[0];

export const SCENE_DETAIL_DEFAULTS = {
  accent: '#409eff',
};
type SceneDetailProps = Partial<typeof SCENE_DETAIL_DEFAULTS>;

const CAM_KEYS: CamKey[] = [
  { frame: 0, cx: 1008, cy: 525, zoom: 1.03 },
  { frame: 75, cx: 1020, cy: 520, zoom: 1.055 },
];
const FOCUS_EASE = Easing.bezier(0.3, 0, 0.25, 1);

export const SceneDetail: React.FC<SceneDetailProps> = (props) => {
  const theme = useVisualTheme();
  const { accent } = { ...sceneDefaults(theme, 'macro', SCENE_DETAIL_DEFAULTS), ...props };
  const frame = useCurrentFrame();
  const orderIn = interpolate(frame, [8, 22], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: FOCUS_EASE,
  });
  const arIn = interpolate(frame, [24, 38], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: FOCUS_EASE,
  });
  const outline = (box: { x: number; y: number; w: number; h: number }, t: number) => ({
    position: 'absolute' as const,
    left: box.x,
    top: box.y,
    width: box.w,
    height: box.h,
    borderRadius: 10,
    border: `2px solid ${accent}`,
    boxShadow: `0 0 0 4px rgba(${theme.accentRgb}, 0.1), 0 18px 40px rgba(20, 34, 56, 0.12)`,
    opacity: t,
    transform: `scale(${1.004 - 0.004 * t})`,
    transformOrigin: 'center center',
    pointerEvents: 'none' as const,
  });

  return (
    <PageCam src="textures/live/order-detail-full.png" pageH={PAGE_H} keys={CAM_KEYS} ease={Easing.bezier(0.33, 0, 0.15, 1)}>
      <div style={outline(ORDER, orderIn)} />
      <div style={outline(RECEIVABLE, arIn)} />
    </PageCam>
  );
};
