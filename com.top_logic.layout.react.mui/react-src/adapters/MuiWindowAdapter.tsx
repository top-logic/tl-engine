import {
  React, useTLState, useTLCommand, useI18N, TLChild, KeyboardScopeProvider, EscapeToClose, useFocusTrap,
  FillBarrier, ButtonDefaults, ToolbarKeepsLabels, rootClassName, tooltipProps, useFloatingFrame, FloatingFrame, FloatingRail,
  useFileDrop, WHOLE_CONTROL, useScrollArea,
  useBarFocus,
} from 'tl-react-bridge';
import type { TLCellProps, WindowStateJson } from 'tl-react-bridge';
import Paper from '@mui/material/Paper';
import DialogTitle from '@mui/material/DialogTitle';
import DialogContent from '@mui/material/DialogContent';
import DialogActions from '@mui/material/DialogActions';
import IconButton from '@mui/material/IconButton';
import type { SxProps, Theme } from '@mui/material/styles';
import { RESIZE_CURSORS, RESIZE_HANDLES, RESIZE_HANDLE_STYLES, useWindowFrame } from './window-frame';
import { CloseIcon, MaximizeIcon, RestoreIcon } from './window-icons';

const { useCallback } = React;

/** Command closing the window. */
const CMD_CLOSE = 'close';

/** The elevation of a dialog in Material UI. */
const WINDOW_ELEVATION = 24;

const I18N_KEYS = {
  'js.window.close': 'Close',
  'js.window.maximize': 'Maximize',
  'js.window.restore': 'Restore',
};

/**
 * The window: a column of title bar, body and footer, at most as wide as the browser window. The
 * position and the size come from the window frame as inline style. The margin at the sides is at
 * least the safe area of the screen (the page has `viewport-fit=cover`), so that a wide window
 * stays beside the notch in landscape, as in dialog.css of the design system.
 */
const WINDOW_SX: SxProps<Theme> = {
  position: 'relative',
  display: 'flex',
  flexDirection: 'column',
  maxWidth: 'calc(100vw - 2 * max(16px, env(safe-area-inset-left), env(safe-area-inset-right)))',
  maxHeight: '80vh',
  overflow: 'hidden',
  outline: 'none',
};

/**
 * A window that is maximized, or in the compact display class, fills the browser window. On a phone (the page has `viewport-fit=cover`) its title bar, body and
 * footer stay out of the safe areas, while its surface reaches the edge, as dialog.css of the design system does.
 * Without safe areas env() is 0 and nothing changes.
 */
const FULLSCREEN_SX: SxProps<Theme> = {
  boxSizing: 'border-box',
  padding: 'env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)',
};

/** The title bar: the title, the toolbar of the title bar and the buttons; the window's grip. */
const TITLE_SX: SxProps<Theme> = {
  display: 'flex',
  alignItems: 'center',
  gap: 1,
  flexShrink: 0,
  cursor: 'grab',
  userSelect: 'none',
  '&:active': { cursor: 'grabbing' },
};

/** The title bar of a window filling the browser window, which cannot be moved. */
const TITLE_FULLSCREEN_SX: SxProps<Theme> = { cursor: 'default', '&:active': { cursor: 'default' } };

/** The title, shortened with an ellipsis where it does not fit. */
const TITLE_TEXT_STYLE: React.CSSProperties = {
  flex: 1,
  minWidth: 0,
  overflow: 'hidden',
  textOverflow: 'ellipsis',
  whiteSpace: 'nowrap',
};

/** The toolbar of the title bar. */
const TOOLBAR_STYLE: React.CSSProperties = { display: 'flex', alignItems: 'center' };

/**
 * The body: flush (the content owns its inset), scrolling what does not fit, separated from title
 * bar and footer by lines. Its layout is the bounded region of the design system (tl-region), which
 * stretches the content to the body's height.
 */
const BODY_SX: SxProps<Theme> = { padding: 0, flex: 1, overflow: 'auto' };

/**
 * The footer: the collapsing toolbar it consists of takes the whole width and gives it up down to
 * its overflow trigger. A toolbar without a command renders nothing, and the footer disappears.
 */
const FOOTER_SX: SxProps<Theme> = { flexShrink: 0, minWidth: 0, '&:empty': { display: 'none' } };

/** A resize handle: an invisible strip over an edge, or a square over a corner. */
const HANDLE_STYLE: React.CSSProperties = { position: 'absolute' };

/**
 * Renders the state of a TopLogic window (module name `TLWindow`) with the surface parts of an MUI
 * dialog: a `Paper` with a `DialogTitle`, a `DialogContent` and `DialogActions`, and `IconButton`s
 * in the title bar.
 *
 * <p>The window stays TopLogic's in everything but its look: the backdrop around it (TLDialog,
 * stacked by the dialog manager) centers it, and the adapter keeps the behaviour of TLWindow with
 * the bridge's means: the modal keyboard scope ({@link KeyboardScopeProvider}) with Escape bound to
 * closing, the focus trap ({@link useFocusTrap}, focus starting at the first field), and moving,
 * resizing and maximizing (see `useWindowFrame`). MUI's `Dialog` is not used: its modal brings a
 * focus trap, an Escape handling, a scroll lock and a stacking of its own, each of which TopLogic
 * already owns.</p>
 *
 * <p>Mapping from the control state to the MUI parts:</p>
 * <ul>
 * <li>title → the text of the `DialogTitle`, which names the window (`aria-labelledby`);</li>
 * <li>toolbar → in the title bar, rendered through {@link TLChild};</li>
 * <li>child → the `DialogContent`, flush and scrolling, rendered through {@link TLChild} behind a
 *     {@link FillBarrier} (the body is bounded by the window); the window is a frame for floating
 *     elements, as TLWindow ({@link useFloatingFrame}): their rails stand directly before and after
 *     the `DialogContent`;</li>
 * <li>footer → the `DialogActions`, rendered through {@link TLChild}: the toolbar of the actions
 *     and the button-bar commands, whose buttons take the appearance `secondary` as in TLWindow
 *     ({@link ButtonDefaults}) and keep their labels in a narrow footer ({@link ToolbarKeepsLabels}):
 *     what does not fit goes into its overflow menu. A footer without commands is not shown;</li>
 * <li>width, height, customWidth, customHeight → the size of the window, as in TLWindow: the size
 *     the user gave the window last replaces the configured one while it fits into the browser
 *     window;</li>
 * <li>resizable → resize handles at the edges and corners (a resize sends `resize` with `width` and
 *     `height`, a double click on a handle `resetSize`), and the maximize `IconButton`, also
 *     reached by a double click on the title bar;</li>
 * <li>the compact display class (a phone) → the window fills the browser window whatever size it is given, as
 *     TLWindow: it is neither moved nor resized, and shows no maximize `IconButton`;</li>
 * <li>closable → the close `IconButton` sends `close`, as does Escape; a window that cannot be
 *     closed shows the button disabled and leaves Escape to the scope around it;</li>
 * <li>fileDrops, fileDropVerdicts → files dropped anywhere on the `Paper` ({@link useFileDrop}), which
 *     shows the state of the drop in `data-tl-state`;</li>
 * <li>hidden → the window is not rendered; the configured CSS class → className of the `Paper`.</li>
 * </ul>
 *
 * <p>Not used: toolbarButtons (TLWindow renders no such buttons either).</p>
 */
const MuiWindowAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<WindowStateJson>>();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const frame = useWindowFrame(state, sendCommand);
  const floating = useFloatingFrame();
  const fileDrop = useFileDrop(WHOLE_CONTROL);

  const resizable = state.resizable === true;
  const maximizable = resizable && frame.maximizable;
  const closable = state.closable !== false;
  const hidden = state.hidden === true;

  const handleClose = useCallback(() => {
    sendCommand(CMD_CLOSE);
  }, [sendCommand]);

  const barFocus = useBarFocus(controlId);
  useFocusTrap(!hidden, frame.windowRef, 'field');

  const scrollArea = useScrollArea();

  if (hidden) {
    return null;
  }

  const titleId = controlId + '-title';
  const maximized = frame.maximized;
  const fullscreen = frame.fullscreen;
  const maximizeLabel = maximized ? i18n['js.window.restore'] : i18n['js.window.maximize'];
  const closeLabel = i18n['js.window.close'];

  return (
    <KeyboardScopeProvider modal label={state.title ?? undefined}>
      {closable && <EscapeToClose onClose={handleClose} />}
      <Paper
        id={controlId}
        ref={frame.windowRef}
        elevation={WINDOW_ELEVATION}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className={rootClassName(state)}
        style={frame.style}
        sx={[WINDOW_SX, fullscreen && FULLSCREEN_SX].filter(Boolean) as SxProps<Theme>}
        data-tl-state={fileDrop.rootState}
        aria-busy={fileDrop.busy || undefined}
        onDragOver={fileDrop.onDragOver}
        onDragLeave={fileDrop.onDragLeave}
        onDrop={fileDrop.onDrop}
      >
        {fileDrop.overlay}
        <DialogTitle
          ref={barFocus}
          component="div"
          sx={[TITLE_SX, fullscreen && TITLE_FULLSCREEN_SX].filter(Boolean) as SxProps<Theme>}
          onPointerDown={fullscreen ? undefined : frame.onTitlePointerDown}
          onDoubleClick={maximizable ? frame.toggleMaximize : undefined}
        >
          <span id={titleId} style={TITLE_TEXT_STYLE}>{state.title ?? ''}</span>
          {!!state.toolbar && (
            <div style={TOOLBAR_STYLE}>
              <TLChild control={state.toolbar} />
            </div>
          )}
          {maximizable && (
            <IconButton size="small" onClick={frame.toggleMaximize} aria-label={maximizeLabel}
              {...tooltipProps(maximizeLabel)}>
              {maximized ? <RestoreIcon /> : <MaximizeIcon />}
            </IconButton>
          )}
          <IconButton size="small" onClick={handleClose} disabled={!closable} aria-label={closeLabel}
            {...tooltipProps(closeLabel)}>
            <CloseIcon />
          </IconButton>
        </DialogTitle>
        <FloatingRail host={floating} edge="top" />
        <DialogContent dividers ref={scrollArea} className="tl-region tl-scroll-area" sx={BODY_SX}>
          <FloatingFrame host={floating}>
            <FillBarrier>
              <TLChild control={state.child} />
            </FillBarrier>
          </FloatingFrame>
        </DialogContent>
        <FloatingRail host={floating} edge="bottom" />
        {!!state.footer && (
          <DialogActions ref={barFocus} sx={FOOTER_SX}>
            <ButtonDefaults appearance="secondary">
              <ToolbarKeepsLabels.Provider value>
                <TLChild control={state.footer} />
              </ToolbarKeepsLabels.Provider>
            </ButtonDefaults>
          </DialogActions>
        )}
        {resizable && !fullscreen && RESIZE_HANDLES.map(dir => (
          <div
            key={dir}
            data-resize={dir}
            style={{ ...HANDLE_STYLE, ...RESIZE_HANDLE_STYLES[dir], cursor: RESIZE_CURSORS[dir] }}
            onPointerDown={event => frame.onResizePointerDown(dir, event)}
            onDoubleClick={frame.resetSize}
          />
        ))}
      </Paper>
    </KeyboardScopeProvider>
  );
};

export default MuiWindowAdapter;
