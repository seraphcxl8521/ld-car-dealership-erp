import { useVisualTheme, themePaint, sceneDefaults } from '../themes/visual-theme';
import { AbsoluteFill, interpolate, useCurrentFrame, Easing } from 'remotion';
import { DigitRoll } from './DigitRoll';


/** Context-level defaults (copy size / palette). Exposed as props so the
 * workbench can edit them per clip; the motion timing stays fixed. Hex values
 * are the sRGB renderings of the original oklch tokens. */
export const TITLE_CARD_DEFAULTS = {
  fontSize: 116,
  ink: '#13110f',    // oklch(18% 0.006 82)
  accent: '#955905', // oklch(52% 0.115 65)
  muted: '#65635f',  // oklch(50% 0.006 82)
  paper: '#f9f6f1',  // oklch(97.5% 0.008 82)
};

/**
 * Paper title card: warm paper field, serif statement letterpressed word by
 * word, amber italic accent word, amber underline growing beneath.
 */
export const PaperTitleCard: React.FC<{
  duration: number;
  words: { text: string; accent?: boolean }[];
  sub?: string;
  subDigits?: string;
  fontSize?: number;
  ink?: string;
  accent?: string;
  muted?: string;
  paper?: string;
}> = (props) => {
  const theme = useVisualTheme();
  const paperStyle = theme.id === 'ink-press';
  const paint = (css: string) => themePaint(theme, css);
  const SERIF = paperStyle ? 'ui-serif, Georgia, "Times New Roman", serif' : theme.font;
  const MONO = (paperStyle ? 'ui-monospace, SFMono-Regular, Menlo, monospace' : theme.font);
  const {duration, words, sub, subDigits, ...style} = props;
  const {fontSize, ink, accent, muted, paper} = {...sceneDefaults(theme, 'title-card', TITLE_CARD_DEFAULTS), ...style};
  const frame = useCurrentFrame();
  const backdrop = paperStyle
    ? paint('radial-gradient(1100px 750px at 50% 42%, oklch(99.3% 0.014 88 / 0.85), transparent 65%)')
    : `linear-gradient(180deg, rgba(${theme.lightRgb}, 0.46), rgba(${theme.pageRgb}, 0) 46%), radial-gradient(980px 620px at 50% 44%, rgba(${theme.accentRgb}, 0.2), transparent 72%)`;
  const fadeOut = interpolate(frame, [duration - 8, duration], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const underline = interpolate(frame, [16, 34], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.3, 0, 0.2, 1),
  });
  const subT = interpolate(frame, [10, 22], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <AbsoluteFill
      style={{
        backgroundColor: paper,
        justifyContent: 'center',
        alignItems: 'center',
        opacity: fadeOut,
        backgroundImage: backdrop,
      }}
    >
      <div style={{ textAlign: 'center', maxWidth: paperStyle ? 1500 : 1680 }}>
        <div
          style={{
            fontFamily: SERIF, fontSize, fontWeight: paperStyle ? 600 : 700,
            lineHeight: paperStyle ? 1.14 : 1.18, color: ink,
            letterSpacing: paperStyle ? '-0.012em' : '-0.025em',
            textShadow: paperStyle ? undefined : '0 12px 36px rgba(5, 12, 24, 0.32)',
            display: 'flex', flexWrap: 'wrap', justifyContent: 'center',
            alignItems: 'baseline', columnGap: paperStyle ? '0.26em' : '0.1em',
            rowGap: '0.03em',
          }}
        >
          {words.map((w, i) => {
            const delay = 4 + i * 4;
            const t = interpolate(frame, [delay, delay + 9], [0, 1], {
              extrapolateLeft: 'clamp',
              extrapolateRight: 'clamp',
              easing: Easing.bezier(0.2, 0.75, 0.3, 1),
            });
            return (
              <span
                key={i}
                style={{
                  opacity: t,
                  transform: `scale(${(paperStyle ? 1.28 : 1.14) - (paperStyle ? 0.28 : 0.14) * t})`,
                  filter: `blur(${(1 - t) * (paperStyle ? 7 : 5)}px)`,
                  display: 'inline-block',
                  fontStyle: paperStyle && w.accent ? 'italic' : 'normal',
                  color: w.accent ? accent : undefined,
                }}
              >
                {w.text}
              </span>
            );
          })}
        </div>
        <div
          style={{
            height: paperStyle ? 6 : 4,
            width: paperStyle ? 220 : 184,
            margin: paperStyle ? '38px auto 0' : '36px auto 0',
            borderRadius: 3,
            background: accent, transform: `scaleX(${underline})`,
            boxShadow: paperStyle ? undefined : `0 0 26px rgba(${theme.accentRgb}, 0.55)`,
          }}
        />
        {sub ? (
          <div style={{ fontFamily: MONO, fontSize: paperStyle ? 26 : 34, letterSpacing: paperStyle ? '0.12em' : '0.08em', color: muted, marginTop: 30, opacity: subT, textTransform: paperStyle ? 'uppercase' : 'none', display: 'flex', justifyContent: 'center', alignItems: 'baseline', gap: '0.5em' }}>
            {subDigits ? <DigitRoll value={subDigits} delay={12} fontSize={paperStyle ? 26 : 34} color={accent} /> : null}
            <span>{sub}</span>
          </div>
        ) : null}
      </div>
    </AbsoluteFill>
  );
};
