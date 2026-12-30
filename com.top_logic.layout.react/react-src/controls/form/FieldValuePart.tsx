import { LINK_REL, LINK_TARGET, React, ThemeIcon, VisibleText, isRepeatedClick, opensPage, usePart } from 'tl-react-bridge';
import type { ColorRole, FieldValuePartProps } from 'tl-react-bridge';

/** What stands in an empty line, so that the line keeps its height. */
const EMPTY_LINE = ' ';

/**
 * The class of the value of the design system. It sets no type: the value takes the type of the
 * place it stands in.
 */
const VALUE_CLASS = 'tl-field-value';

/** The class of a value shown with its line breaks. */
const MULTILINE_CLASS = 'tl-field-value--multiline';

/**
 * The classes of a multi-line value shown as it is written: in the code type, lines not wrapped, a
 * line wider than the value scrolling horizontally.
 */
const PREFORMATTED_CLASS = 'tl-field-value--preformatted tl-type-code';

/** The class of the element holding a multi-line value and its action side by side. */
const GROUP_CLASS = 'tl-field-value-group';

/** The class of the action of a multi-line value. */
const ACTION_CLASS = 'tl-field-value-group__action';

/** The class of the text of the value, which ends with an ellipsis where it is cut off. */
const TEXT_CLASS = 'tl-field-value__text';

/** The class of the text after the value, e.g. a unit. */
const SUFFIX_CLASS = 'tl-field-value__suffix';

/** The address of a link that runs an action instead of leading to an address. */
const ACTION_HREF = '#';

/** The class of the icon ahead of the text. */
const ICON_CLASS = 'tl-icon-sm';

/** The classes, without the empty ones, joined. */
function classes(...names: (string | false | undefined)[]): string {
  return names.filter(Boolean).join(' ');
}

/**
 * The value of a color role: the part `Chip` of that role, holding icon and text. The chip is looked
 * up only for a value that has a role.
 */
function RolePill({ colorRole, icon, text }: { colorRole: ColorRole; icon?: string; text: string }) {
  const Chip = usePart('Chip');
  return <Chip colorRole={colorRole} icon={icon} label={text} />;
}

/**
 * The TopLogic drawing of the part `FieldValue` ({@link FieldValuePartProps}): the read-only value
 * of the design system (tl-field-value).
 *
 * <p>The value is a `span`, or an `a` where it points somewhere or runs an action, with the icon
 * ahead of the text in a `tl-field-value__text` that ends with an ellipsis. A link opens its
 * address in a window of its own (`target="_blank"`), one in the same window has neither target nor
 * relation. A link running an action has the address `#`, which it does not follow; a double click runs
 * the action once. A link is not
 * draggable itself, so that grabbing it drags the row or card around it. A multi-line
 * value is a `div` with the class `tl-field-value--multiline` and one `tl-field-value__text` per
 * line, so that its line breaks show without a white-space rule. A preformatted multi-line value
 * also has the classes `tl-field-value--preformatted` and `tl-type-code`. A multi-line value with
 * an action stands in a `tl-field-value-group` (which carries the className) beside a
 * `tl-field-value-group__action` holding the action, so that the action takes room of its own and
 * covers no line.</p>
 *
 * <p>A value of a color role is the part `Chip` of that role inside the value, icon and label side by
 * side within it; a value without a text shows no empty tinted box.</p>
 *
 * <p>With markInvisible, the text is drawn by `VisibleText`, which names each invisible character in a
 * `tl-invisible-character`.</p>
 *
 * <p>A suffix of a single-line value stands after its text in a `tl-field-value__suffix`; a value
 * without a text shows no suffix either.</p>
 */
const FieldValuePart: React.FC<FieldValuePartProps> = ({
  id, text, href, sameWindow, multiline, preformatted, markInvisible, icon, onClick, colorRole, action, suffix, className, ...attributes
}) => {
  const shown = (part: string) => (markInvisible ? <VisibleText text={part} /> : part);
  if (multiline) {
    const value = (
      <div id={id}
        className={classes(VALUE_CLASS, MULTILINE_CLASS, preformatted && PREFORMATTED_CLASS, !action && className)}
        {...attributes}>
        {text.split('\n').map((line, index) => (
          <span key={index} className={TEXT_CLASS}>{line === '' ? EMPTY_LINE : shown(line)}</span>
        ))}
      </div>
    );
    if (!action) return value;
    return (
      <div className={classes(GROUP_CLASS, className)}>
        {value}
        <span className={ACTION_CLASS}>{action}</span>
      </div>
    );
  }
  // A pill is drawn around content only: a value without a text shows no empty tinted box.
  const content = colorRole !== undefined && colorRole !== 'neutral' && text !== ''
    ? <RolePill colorRole={colorRole} icon={icon} text={text} />
    : (
      <>
        {icon && <ThemeIcon encoded={icon} className={ICON_CLASS} />}
        {text !== '' && <span className={TEXT_CLASS}>{shown(text)}</span>}
      </>
    );
  const withSuffix = suffix && text !== ''
    ? <>{content}<span className={SUFFIX_CLASS}>{suffix}</span></>
    : content;
  if (href !== undefined) {
    // Only a page gets a window of its own: an e-mail to write or a number to call opens in another
    // application, and a window opened for it would stay empty.
    const ownWindow = !sameWindow && opensPage(href);
    return (
      <a id={id} className={classes(VALUE_CLASS, className)} href={href} draggable={false}
        target={ownWindow ? LINK_TARGET : undefined} rel={ownWindow ? LINK_REL : undefined} {...attributes}>
        {withSuffix}
      </a>
    );
  }
  if (onClick !== undefined) {
    const handleClick = (event: React.MouseEvent<HTMLElement>) => {
      event.preventDefault();
      if (!isRepeatedClick(event)) {
        onClick(event);
      }
    };
    return (
      <a id={id} className={classes(VALUE_CLASS, className)} href={ACTION_HREF} draggable={false} onClick={handleClick}
        {...attributes}>
        {withSuffix}
      </a>
    );
  }
  return (
    <span id={id} className={classes(VALUE_CLASS, className)} {...attributes}>
      {withSuffix}
    </span>
  );
};

export default FieldValuePart;
