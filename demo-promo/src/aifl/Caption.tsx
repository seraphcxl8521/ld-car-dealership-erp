import { useVisualTheme, sceneDefaults } from '../themes/visual-theme';
import { interpolate, useCurrentFrame } from 'remotion';


/** Context-level defaults, editable per clip in the workbench (hex = sRGB of the oklch tokens). */
export const CAPTION_DEFAULTS = {
  bottom: 72,
  fontSize: 22,
  color: '#575552',  // oklch(45% 0.006 82)
  accent: '#955905', // oklch(52% 0.115 65)
};

/** Screen-space narration caption: a mono UI info-strip at the bottom of the
 * frame, led by a small amber square. Fades/rises in over 8 frames and fades
 * out over the last 8 of its window. */
export const Caption: React.FC<{
  text: string;
  duration: number;
  bottom?: number;
  fontSize?: number;
  color?: string;
  accent?: string;
}> = (props) => {
  const theme = useVisualTheme();
  const paperStyle = theme.id === 'ink-press';
  const MONO = (paperStyle ? 'ui-monospace, SFMono-Regular, Menlo, monospace' : theme.font);
  const {text, duration, ...style} = props;
  const {fontSize, color, accent, bottom} = {...sceneDefaults(theme, 'caption', CAPTION_DEFAULTS), ...style};
  const frame = useCurrentFrame();
  const inT = interpolate(frame, [0, 8], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const outT = interpolate(frame, [duration - 8, duration], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <div
      style={{
        position: 'absolute',
        left: 0,
        right: 0,
        bottom,
        display: 'flex',
        justifyContent: 'center',
        alignItems: 'center',
        gap: 14,
        fontFamily: MONO,
        fontSize,
        letterSpacing: paperStyle ? '0.14em' : '0.03em',
        ...(!paperStyle ? {
          left: '50%',
          right: 'auto',
          width: 'max-content',
          maxWidth: '88%',
          padding: '10px 22px',
          borderRadius: 999,
          background: theme.surface,
          border: `1px solid ${theme.border}`,
          boxShadow: `0 12px 34px rgba(${theme.shadowRgb}, 0.36)`,
          fontWeight: 500,
          lineHeight: 1.25,
        } : {}),
        textTransform: paperStyle ? 'uppercase' : 'none',
        color,
        opacity: inT * outT,
        transform: paperStyle ? `translateY(${(1 - inT) * 8}px)` : `translate(-50%, ${(1 - inT) * 8}px)`,
        pointerEvents: 'none',
      }}
    >
      <span style={{ width: paperStyle ? 6 : 8, height: paperStyle ? 6 : 8, borderRadius: paperStyle ? 0 : 2, background: accent, display: 'block', flexShrink: 0, boxShadow: paperStyle ? undefined : `0 0 14px rgba(${theme.accentRgb}, 0.55)` }} />
      <span>{text}</span>
    </div>
  );
};
