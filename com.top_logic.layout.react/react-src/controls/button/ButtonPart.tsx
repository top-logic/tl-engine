import { React, ThemeIcon, buttonPartAttributes, buttonLinkAttributes, buttonKeyHint, StateBadge, useButtonDefaults } from 'tl-react-bridge';
import type { ButtonPartProps, PartRef } from 'tl-react-bridge';
import { buttonClassName } from './buttonClassName';

/**
 * The TopLogic drawing of the part `Button` ({@link ButtonPartProps}): a native button with the
 * classes of the design system ({@link buttonClassName}), or an entry of a menu (tl-menu__item)
 * for the appearance `menu-item`.
 *
 * <p>A link ({@link ButtonPartProps.href}) is an anchor with the same classes
 * ({@link buttonLinkAttributes}).</p>
 *
 * <p>A button showing its icon alone is a square icon button; drawn small (asked for, or by a table row around
 * it, {@link ButtonDefaultsValue.small}), it carries a small icon. Beside a label the icon is small. A checked
 * radio entry reads strong, like the entry in force: a menu entry has no check mark of its own.
 * The label is drawn in the label element of the button or of the menu entry.</p>
 *
 * <p>A button covering a display ({@link ButtonPartProps.cover}) is an empty button stretched over it
 * (tl-button-cover__button).</p>
 *
 * <p>A badge ({@link ButtonPartProps.badge}) is drawn through the part `Badge` after the label, and
 * over the corner of the icon of a button showing its icon alone (tl-icon-badge).</p>
 *
 * <p>A menu entry showing its key ({@link buttonKeyHint}) draws it at the end of the entry
 * (tl-menu__value), hidden from the accessible name, which `aria-keyshortcuts` completes.</p>
 */
const ButtonPart: React.FC<ButtonPartProps> = (props) => {
  const {
    id, ref, href, target: _target, label, image, display, appearance, danger, small, active, checked, radio,
    disabled, busy, cover, tabIndex, tooltip: _tooltip, keyGesture: _keyGesture, keyHint: _keyHint, badge, className, onClick: press,
    onMouseDown, onPointerDown, onKeyDown, ...attributes
  } = props;
  // A busy button keeps the focus: it is not disabled, its press is dropped.
  const onClick = busy ? undefined : press;
  const iconOnly = display === 'icon-only';
  // A button showing no icon shows its label, also in icon-only mode.
  const showLabel = !iconOnly || !image;
  // Small applies to a button that shows its icon alone: asked for, or said by the container (a table row).
  const defaults = useButtonDefaults();
  const smallIcon = iconOnly && !!image && (small === true || defaults.small === true);
  // An entry of a menu is drawn by the menu, a button by the button.
  const asMenuItem = appearance === 'menu-item';
  const block = asMenuItem ? 'tl-menu' : 'tl-button';
  // A menu entry shows its key at the right of the label; aria-keyshortcuts announces it.
  const menuKey = asMenuItem ? buttonKeyHint(props) : null;

  const classes = buttonClassName({
    appearance, danger, small: smallIcon, icon: iconOnly && !!image, cover, current: active || (radio === true && checked === true), extra: className,
  });
  const icon = image && display !== 'label-only' && (
    <ThemeIcon encoded={image} className={block + '__icon ' + (showLabel || smallIcon ? 'tl-icon-sm' : 'tl-icon-md')} />
  );
  const content = cover ? null : (
    <>
      {icon && badge && !showLabel ? (
        // The badge over the corner of the icon: the element around the part places it (view-layer/parts.md).
        <span className="tl-icon-badge">
          {icon}
          <span className="tl-icon-badge__count"><StateBadge badge={badge} alone={true} /></span>
        </span>
      ) : icon}
      {showLabel && <span className={block + '__label'}>{label}</span>}
      {/* The space separates label and count in the accessible name; the flex layout does not draw it. */}
      {showLabel && badge && <>{' '}<StateBadge badge={badge} alone={false} /></>}
      {menuKey !== null && <span className="tl-menu__value tl-type-body" aria-hidden="true">{menuKey}</span>}
    </>
  );

  if (href !== undefined) {
    return (
      <a
        id={id}
        ref={ref as PartRef<HTMLAnchorElement>}
        onClick={onClick}
        onMouseDown={onMouseDown}
        onPointerDown={onPointerDown}
        onKeyDown={onKeyDown}
        tabIndex={tabIndex}
        className={classes}
        {...buttonLinkAttributes(props)}
        {...buttonPartAttributes(props)}
        {...attributes}
      >
        {content}
      </a>
    );
  }

  return (
    <button
      type="button"
      id={id}
      ref={ref as PartRef<HTMLButtonElement>}
      onClick={onClick}
      onMouseDown={onMouseDown}
      onPointerDown={onPointerDown}
      onKeyDown={onKeyDown}
      disabled={disabled}
      tabIndex={tabIndex}
      className={classes}
      {...buttonPartAttributes(props)}
      {...attributes}
    >
      {content}
    </button>
  );
};

export default ButtonPart;
