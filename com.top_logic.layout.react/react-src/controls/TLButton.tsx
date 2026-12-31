import { React, TLChild, isRepeatedClick, useTLState, useGuardedCommand, useKeyboardBinding, useKeyNames, rootClassName, usePart, leavePage } from 'tl-react-bridge';
import type { TLCellProps, ButtonStateJson, ButtonAppearance, ButtonPartProps, buttonPartAttributes, ThemeIcon } from 'tl-react-bridge';
import { useButtonPresentation } from './button/useButtonPresentation';

const { useCallback } = React;

/**
 * Props accepted when TLButton is used as a sub-component inside a composite control.
 */
export interface TLButtonProps {
  /** The command name to send on click.  Defaults to "click". */
  command?: string;
  /** The button label.  Defaults to state.label. */
  label?: string;
  /** Encoded theme image for the button icon.  Defaults to state.image. */
  image?: string;
  /** Whether the button is disabled.  Defaults to state.disabled. */
  disabled?: boolean;
  /** Display mode.  Defaults to state.displayMode or "label-only". */
  displayMode?: ButtonStateJson.DisplayMode;
  /** Appearance; defaults to state.appearance, then the container's ButtonDefaults, then "secondary". */
  appearance?: ButtonAppearance;
  /** Destructive action; defaults to state.tone === "danger". */
  danger?: boolean;
}

/**
 * A button rendered via React that sends a command to the server.
 *
 * <p>Supports three display modes (via {@code state.displayMode} or the {@code displayMode}
 * prop):</p>
 * <ul>
 *   <li>{@code icon-only} — only the theme icon is shown, the label serves as tooltip.</li>
 *   <li>{@code icon-label} — theme icon and label side by side, the label serves as tooltip while
 *       it is clipped or hidden.</li>
 *   <li>{@code label-only} — plain text button, the label serves as tooltip while it is clipped or
 *       hidden.</li>
 * </ul>
 *
 * <p>An explicit tooltip from {@code state.tooltip} wins over all of this and is shown whatever
 * the button displays. The conditional label tooltip is declared by the part
 * ({@link buttonPartAttributes}), so a button whose label a compact toolbar drops keeps naming itself, while a button reading out its
 * label offers no tooltip that merely repeats it.</p>
 *
 * <p>The icon is supplied as a {@code ThemeImage} encoded form via {@code state.image} and
 * rendered through {@link ThemeIcon}. In {@code label-only} mode the icon is not rendered. A
 * compact toolbar tells its buttons through {@code ButtonDefaults.iconOnly} to present themselves
 * by their icon: a button that shows its icon then drops its label and becomes a square icon
 * button. The label always provides the accessible name via {@code aria-label} when the icon is
 * present, and the tooltip carries it, so the compact button stays named.</p>
 *
 * <p>Inside a menu ({@code ButtonDefaults.appearance} {@code menu-item}) the button is an entry
 * of that menu: it shows its label (with its icon, if it has one), takes the role
 * {@code menuitem} and joins the menu's roving tabindex. An active button - the alternative in
 * force - is marked there as the menu marks it: {@code aria-current} and strong text, instead of
 * {@code aria-pressed}.</p>
 *
 * <p>The button is drawn by the part {@code Button} ({@link usePart}, {@link ButtonPartProps}):
 * this control resolves what the part shows from its state and its container, and handles the
 * click, the keyboard gesture and the navigation.</p>
 *
 * <p>The badge of the command ({@code state.badge}) is drawn by the part: after the label, at the
 * corner of the icon of a button showing its icon alone, and part of the accessible name.</p>
 *
 * <p>A button with a content ({@code state.content}) displays that control instead of its icon and its
 * label. The button cannot contain it, as the control may contain links, buttons or fields, which a
 * button must not: the control stands inert beside a button covering it ({@link ButtonPartProps.cover}),
 * which is the one element that is pressed, focused and named. A double click presses it once, like a
 * link.</p>
 *
 * <p>The button sends its command through {@link useGuardedCommand}: a click (or keyboard gesture)
 * while the command of an earlier one still awaits its answer is ignored, also when the earlier one
 * was at another control offering the same command ({@code state.commandId}).</p>
 */
const TLButton: React.FC<TLCellProps & TLButtonProps> = ({ controlId, command, label, image, disabled, displayMode, appearance, danger }) => {
  const state = useTLState<Partial<ButtonStateJson>>();
  const sendCommand = useGuardedCommand();

  const resolvedCommand = command ?? 'click';
  const resolvedLabel = label ?? state.label;
  const resolvedImage = image ?? state.image;
  const resolvedDisabled = disabled ?? state.disabled === true;
  // The button's command is the alternative currently in force (e.g. the active theme) or a
  // pressed toggle; marked visually and reported to assistive technology as pressed - in a menu as
  // the current entry.
  const resolvedActive = state.active === true;
  const resolvedHidden = state.hidden === true;
  const tooltip = state.tooltip;
  const { appearance: resolvedAppearance, display: mode } = useButtonPresentation({
    image: resolvedImage,
    displayMode: displayMode ?? state.displayMode,
    appearance: appearance ?? state.appearance,
  });
  const resolvedDanger = danger ?? state.tone === 'danger';
  // Additional CSS classes declared on the command this button renders. A destructive command is
  // not a class but its tone (`state.tone`).
  const cssClasses = state.cssClasses;
  // When set, clicking navigates the browser directly (e.g. an external SSO redirect) instead of
  // dispatching a server command - this avoids depending on the asynchronous SSE round-trip.
  const navigateUrl = state.navigateUrl;
  // Whether that target gets a window of its own, for a destination the user comes back from while
  // this page keeps running (e.g. a re-authentication at an external provider). The window is opened
  // from the click handler, so it is a window the user asked for and not a blocked pop-up, and it is
  // a window of this page, which is what lets the page it shows close it when it is done.
  const navigateNewWindow = state.navigateNewWindow === true;
  // The file chooser a click opens, for a command that uploads files.
  const fileChooser = state.fileChooser;
  const commandId = state.commandId;

  const handleClick = useCallback(() => {
    if (navigateUrl) {
      if (navigateNewWindow) {
        // A window of this page: a page can only close a window that was opened from a page, so
        // the target closes itself once its work is done.
        window.open(navigateUrl, '_blank');
      } else {
        leavePage(navigateUrl);
      }
      return;
    }
    sendCommand(resolvedCommand, undefined, { fileChooser, commandId });
  }, [sendCommand, resolvedCommand, navigateUrl, navigateNewWindow, fileChooser, commandId]);

  const handleCoverClick = useCallback((event: React.MouseEvent) => {
    if (!isRepeatedClick(event)) {
      handleClick();
    }
  }, [handleClick]);

  // Trigger this button when its declared keyboard gesture fires within the enclosing scope.
  // A hidden or disabled button declines (returns false) so the gesture falls through.
  const keyGesture = state.keyGesture;
  useKeyboardBinding(keyGesture, () => {
    if (resolvedDisabled || resolvedHidden) {
      return false;
    }
    handleClick();
    return true;
  }, () => (resolvedDisabled || resolvedHidden ? null : resolvedLabel || tooltip));

  const Button = usePart('Button');
  // The part shows the key in the language of the user interface (buttonKeyHint); the button renders
  // again when the names of the keys arrive.
  useKeyNames();

  // A hidden button renders nothing: its empty wrapper (e.g. a toolbar item) can then collapse,
  // so the visible buttons stay flush with the toolbar edge. The keyboard binding above stays
  // registered and declines while hidden.
  if (resolvedHidden) {
    return null;
  }

  const content = state.content;
  const button = (
    <Button
      id={controlId}
      label={resolvedLabel}
      image={resolvedImage}
      display={mode}
      appearance={resolvedAppearance}
      danger={resolvedDanger}
      small={state.size === 'small'}
      active={resolvedActive}
      checked={state.toggle === true ? resolvedActive : undefined}
      disabled={resolvedDisabled}
      tooltip={tooltip}
      keyGesture={keyGesture || undefined}
      keyHint={state.keyHint === true}
      badge={state.badge}
      cover={content != null}
      className={content != null ? undefined : rootClassName(state, cssClasses)}
      onClick={content != null ? handleCoverClick : handleClick}
    />
  );
  if (content == null) {
    return button;
  }
  return (
    <span className={`tl-button-cover ${rootClassName(state, cssClasses) ?? ''}`.trim()}
      data-tl-state={resolvedDisabled ? 'disabled' : undefined}>
      <span className="tl-button-cover__content" inert={true}><TLChild control={content} /></span>
      {button}
    </span>
  );
};

export default TLButton;
