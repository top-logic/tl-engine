import { React, useTLState, useTLCommand, useI18N, rootClassName, useDisplayClass, ThemeIcon, wayBackProps } from 'tl-react-bridge';
import type { TLCellProps, BreadcrumbStateJson } from 'tl-react-bridge';
import Breadcrumbs from '@mui/material/Breadcrumbs';
import Link from '@mui/material/Link';
import Typography from '@mui/material/Typography';
import { ICON_WITH_LABEL_CLASS, TOUCH_TARGET } from './button-look';

const { useCallback } = React;

/** Command jumping back to an item of the trail. */
const CMD_NAVIGATE = 'navigate';

/** Argument of {@link CMD_NAVIGATE}: the ID of the item. */
const ARG_ITEM_ID = 'itemId';

/** The name of the trail for assistive technology, with its English default (TLBreadcrumb's). */
const I18N_KEYS = {
  'js.breadcrumb.label': 'Breadcrumb',
};

/** The glyph before the label of the way back, decoration only. */
const BACK_ICON = 'css:fa-solid fa-chevron-left';

/**
 * Renders the state of a TopLogic breadcrumb (module name `TLBreadcrumb`) with the MUI
 * `Breadcrumbs`.
 *
 * <p>Mapping from the control state:</p>
 * <ul>
 * <li>items → one entry per item: every item but the last is a `Link` rendered as a button,
 *     whose click sends `navigate` with the argument `itemId` naming the item; the last item, the
 *     current location, is a `Typography` marked `aria-current="page"`;</li>
 * <li>hidden → nothing is rendered; the configured CSS class → className of the `Breadcrumbs`.</li>
 * </ul>
 *
 * <p>In the compact display class ({@link useDisplayClass}, a phone) the trail shows only the way back, as
 * TLBreadcrumb does: the `Link` to the item before the last, led by a back glyph and at least a touch target
 * ({@link TOUCH_TARGET}) large. A trail of a single item has no way back: only a hidden element
 * remains, whose mark ({@link wayBackProps}) tells the design system to leave out the row the trail stands in.</p>
 *
 * <p>The separator is the one of MUI. Like TLBreadcrumb, the trail shows every item in the regular display class:
 * MUI's collapsing of a long trail is switched off. Like TLBreadcrumb, the trail does not wrap and never
 * gets wider than its container: the items shrink, each on one line with an ellipsis.</p>
 */
/** Keeps the trail on one line within its container, the items shrinking with an ellipsis. */
const ONE_LINE_TRAIL = {
  minWidth: 0,
  maxWidth: '100%',
  '& .MuiBreadcrumbs-ol': { flexWrap: 'nowrap', minWidth: 0 },
  '& .MuiBreadcrumbs-li': { minWidth: 0 },
  '& .MuiBreadcrumbs-separator': { flex: 'none' },
} as const;

/** One item of the trail on one line, cut off with an ellipsis where its room is too narrow. */
const ONE_LINE_ITEM = {
  display: 'block',
  maxWidth: '100%',
  overflow: 'hidden',
  textOverflow: 'ellipsis',
  whiteSpace: 'nowrap',
} as const;

/** The trail reduced to the way back never gives way below the touch target of its link. */
const BACK_TRAIL = { ...ONE_LINE_TRAIL, minWidth: TOUCH_TARGET } as const;

/** The way back: glyph and label side by side, a touch target large. */
const BACK_LINK = {
  display: 'flex',
  alignItems: 'center',
  gap: 0.5,
  maxWidth: '100%',
  minWidth: TOUCH_TARGET,
  minHeight: TOUCH_TARGET,
} as const;

/** The label of the way back gives way to the glyph, with an ellipsis. */
const BACK_LABEL_STYLE: React.CSSProperties = {
  minWidth: 0,
  overflow: 'hidden',
  textOverflow: 'ellipsis',
  whiteSpace: 'nowrap',
};

const MuiBreadcrumbAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<BreadcrumbStateJson>>();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const compact = useDisplayClass() === 'compact';

  const navigate = useCallback((itemId: string) => {
    sendCommand(CMD_NAVIGATE, { [ARG_ITEM_ID]: itemId });
  }, [sendCommand]);

  if (state.hidden === true) {
    return null;
  }

  const items = state.items ?? [];
  const wayBack = wayBackProps(items.length);

  if (compact) {
    const parent = items[items.length - 2];
    if (parent === undefined) {
      return <div id={controlId} className={rootClassName(state)} {...wayBack} hidden />;
    }
    return (
      <Breadcrumbs id={controlId} className={rootClassName(state)} sx={BACK_TRAIL} aria-label={i18n['js.breadcrumb.label']} {...wayBack}>
        <Link component="button" type="button" variant="body2" underline="hover" color="inherit" sx={BACK_LINK}
          onClick={() => navigate(parent.id)}>
          <ThemeIcon encoded={BACK_ICON} className={ICON_WITH_LABEL_CLASS} />
          <span style={BACK_LABEL_STYLE}>{parent.label}</span>
        </Link>
      </Breadcrumbs>
    );
  }

  return (
    <Breadcrumbs id={controlId} className={rootClassName(state)} maxItems={Math.max(items.length, 1)} sx={ONE_LINE_TRAIL} aria-label={i18n['js.breadcrumb.label']} {...wayBack}>
      {items.map((item, index) => (index === items.length - 1
        ? (
          <Typography key={item.id} variant="body2" color="textPrimary" aria-current="page" noWrap>
            {item.label}
          </Typography>
        )
        : (
          <Link key={item.id} component="button" type="button" variant="body2" underline="hover"
            color="inherit" sx={ONE_LINE_ITEM} onClick={() => navigate(item.id)}>
            {item.label}
          </Link>
        )))}
    </Breadcrumbs>
  );
};

export default MuiBreadcrumbAdapter;
