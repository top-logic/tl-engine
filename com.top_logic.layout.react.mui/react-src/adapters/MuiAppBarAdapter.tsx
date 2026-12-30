import { React, useTLState, TLChild, ButtonDefaults, rootClassName, stateAttr, useBarTitleHidden, useDisplayClass, useBarFocus } from 'tl-react-bridge';
import type { TLCellProps, AppBarStateJson, ChildControlJson } from 'tl-react-bridge';
import AppBar from '@mui/material/AppBar';
import Toolbar from '@mui/material/Toolbar';
import Typography from '@mui/material/Typography';
import Box from '@mui/material/Box';
import type { SxProps, Theme } from '@mui/material/styles';
import { TOUCH_TARGET } from './button-look';

/** The elevation of an elevated bar, the one MUI gives an app bar by default. */
const ELEVATION = 4;

/**
 * The color of the bar: the neutral surface of MUI with the primary text color. On it the
 * controls placed in the bar - the buttons with their primary color, the texts - keep the colors
 * they have on the page; on the MUI default `primary` they would stand blue on blue.
 */
const COLOR = 'default';

/**
 * The safe area of the screen (the page has `viewport-fit=cover`): the bar reaches the edge, and its content stays
 * below the notch. Without safe areas env() is 0 and nothing changes, as in app-bar.css of the design system.
 */
const APP_BAR_SX: SxProps<Theme> = { paddingTop: 'env(safe-area-inset-top)' };

/**
 * The space between the parts of the bar, in units of the MUI spacing. The gutters of the MUI `Toolbar` become at
 * least the safe area at the sides, which is beside the notch in landscape.
 */
const TOOLBAR_SX: SxProps<Theme> = theme => ({
  gap: 1,
  paddingLeft: `max(${theme.spacing(2)}, env(safe-area-inset-left))`,
  paddingRight: `max(${theme.spacing(2)}, env(safe-area-inset-right))`,
  [theme.breakpoints.up('sm')]: {
    paddingLeft: `max(${theme.spacing(3)}, env(safe-area-inset-left))`,
    paddingRight: `max(${theme.spacing(3)}, env(safe-area-inset-right))`,
  },
});

/**
 * A slot showing nothing takes no room, neither width nor gap: only wrappers (`div`) stand in it, as for a slot of
 * the view without a contribution, for the menu button on a wide screen, and for a breadcrumb without a way back on
 * a phone.
 */
const EMPTY_SLOT = { '&:not(:has(:not(div)))': { display: 'none' } } as const;

/**
 * The slots of the bar, laid out by MUI: the actions take the room left and give way first, down to the overflow
 * button of their toolbar, the title last.
 */
const LEADING_SX: SxProps<Theme> = { display: 'flex', flex: 'none', alignItems: 'center', ...EMPTY_SLOT };
const CHILDREN_SX: SxProps<Theme> = {
  display: 'flex', flex: '0 1 auto', alignItems: 'center', gap: 1, minWidth: 0, ...EMPTY_SLOT,
};
const ACTIONS_SX: SxProps<Theme> = {
  display: 'flex', flex: '1 1 0', justifyContent: 'flex-end', minWidth: 'var(--tl-size-control)', '&:empty': { display: 'none' },
};
const TRAILING_SX: SxProps<Theme> = { display: 'flex', flex: 'none', alignItems: 'center', gap: 1, ml: 'auto' };

/** Hides an element visually and keeps it for assistive technology. */
const VISUALLY_HIDDEN = {
  position: 'absolute', width: '1px', height: '1px', overflow: 'hidden', clipPath: 'inset(50%)', whiteSpace: 'nowrap',
} as const;

/**
 * The end of the bar in the compact display class: a label standing beside an icon in the trigger of a menu (the
 * CSS class `tl-button__label` the view gives the text) is hidden visually and stays the accessible name;
 * the trigger is at least a touch target ({@link TOUCH_TARGET}) large. A label without an icon before it stays, also
 * when an arrow or a badge follows it.
 */
const TRAILING_COMPACT_SX: SxProps<Theme> = {
  ...TRAILING_SX as object,
  '& .tl-button__label:not(:first-child)': VISUALLY_HIDDEN,
  '& .MuiButton-root:has(.tl-button__label:not(:first-child))': {
    minWidth: TOUCH_TARGET, minHeight: TOUCH_TARGET, padding: 0,
  },
};

/** The title: as wide as its text, truncated when the bar is short of room. */
const TITLE_SX: SxProps<Theme> = { flex: '0 1 auto', minWidth: 0 };

/** The title in the compact display class: it gives way before the children, which hold the way back. */
const TITLE_COMPACT_SX: SxProps<Theme> = { flex: '0 1000 auto', minWidth: 0 };

/** The title the bar leaves too little room to be read: gone from the layout, still the heading of the page. */
const TITLE_HIDDEN_SX: SxProps<Theme> = VISUALLY_HIDDEN;

/**
 * Renders the state of a TopLogic app bar (module name `TLAppBar`) with the MUI `AppBar`
 * (`position="static"`, color `default`) and its `Toolbar`.
 *
 * <p>The adapter lays out its slots with MUI; it follows the state contract (state.proto), not the stylesheets of
 * TopLogic.</p>
 *
 * <p>Mapping from the control state:</p>
 * <ul>
 * <li>title → a `Typography` (`h6`, as heading `h1`), truncated with an ellipsis; where it is too short of room to be
 *     read, it is hidden visually as in TLAppBar ({@link useBarTitleHidden}) and gives its room away;</li>
 * <li>leading, children, actions, trailing → their slots, each control rendered through
 *     {@link TLChild}; the buttons of the actions take the appearance `ghost` as in TLAppBar
 *     ({@link ButtonDefaults});</li>
 * <li>variant `flat` (default) → elevation 0; `elevated` → the elevation of an MUI app bar;</li>
 * <li>hidden → nothing is rendered; the configured CSS class → className of the `AppBar`.</li>
 * </ul>
 *
 * <p>In the compact display class ({@link useDisplayClass}, a phone) the buttons and menu triggers at the end of the
 * bar show their icon alone, as in TLAppBar: a button becomes an icon button named by its label, which is also its
 * tooltip ({@link ButtonDefaults} `iconOnly`), the label in a menu trigger is hidden visually. What shows no icon
 * keeps its label. The title gives way before the children, so that the way back of a breadcrumb stays.</p>
 *
 * <p>When a toolbar leaves with its last command, the `AppBar` takes the focus of the command ({@link useBarFocus}).</p>
 */
const MuiAppBarAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<AppBarStateJson>>();
  const compact = useDisplayClass() === 'compact';

  const { title, leading, children, actions, trailing } = state;
  const { barRef, titleRef, titleHidden } = useBarTitleHidden<HTMLDivElement>(
    [title, leading, children, actions, trailing, compact, state.hidden]);

  const barFocus = useBarFocus(controlId);

  if (state.hidden === true) {
    return null;
  }

  const inline: ChildControlJson[] = children ?? [];
  const titleSx = titleHidden ? TITLE_HIDDEN_SX : compact ? TITLE_COMPACT_SX : TITLE_SX;

  return (
    <AppBar ref={barFocus} id={controlId} position="static" color={COLOR} className={rootClassName(state)}
      elevation={state.variant === 'elevated' ? ELEVATION : 0} sx={APP_BAR_SX}>
      <Toolbar ref={barRef} sx={TOOLBAR_SX}>
        {!!leading && (
          <Box data-slot="leading" sx={LEADING_SX}>
            <TLChild control={leading} />
          </Box>
        )}
        <Typography variant="h6" component="h1" noWrap ref={titleRef} sx={titleSx}
          data-tl-state={stateAttr(titleHidden && 'hidden')}>{title ?? ''}</Typography>
        {inline.length > 0 && (
          <Box data-slot="children" sx={CHILDREN_SX}>
            {inline.map(child => <TLChild key={child.controlId} control={child} />)}
          </Box>
        )}
        {actions != null && (
          <ButtonDefaults appearance="ghost">
            <Box data-slot="actions" sx={ACTIONS_SX}>
              <TLChild control={actions} />
            </Box>
          </ButtonDefaults>
        )}
        {!!trailing && (
          <ButtonDefaults iconOnly={compact}>
            <Box data-slot="trailing" sx={compact ? TRAILING_COMPACT_SX : TRAILING_SX}>
              <TLChild control={trailing} />
            </Box>
          </ButtonDefaults>
        )}
      </Toolbar>
    </AppBar>
  );
};

export default MuiAppBarAdapter;
