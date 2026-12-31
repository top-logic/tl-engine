import { React, ThemeIcon, isRepeatedClick, opensPage, usePart } from 'tl-react-bridge';
import type { ColorRole, FieldValuePartProps } from 'tl-react-bridge';
import Link from '@mui/material/Link';
import Typography from '@mui/material/Typography';
import Box from '@mui/material/Box';

/** What stands in an empty line of a multi-line value, so that the line keeps its height. */
const EMPTY_LINE = ' ';

/** The style of a line of a multi-line value: a block of its own. */
const LINE_STYLE: React.CSSProperties = { display: 'block' };

/**
 * The style of a multi-line value shown as it is written: the code font of the design system, lines
 * not wrapped, a value with a wide line scrolling horizontally.
 */
const PREFORMATTED_SX = { fontFamily: 'var(--tl-font-family-mono)', whiteSpace: 'pre', overflowX: 'auto' } as const;

/** The layout of a multi-line value with an action: the value, and the action at the top end beside it. */
const WITH_ACTION_SX = {
  display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) auto', alignItems: 'start', columnGap: 0.5,
} as const;

/** Size class of the design system for the icon ahead of the text. */
const ICON_CLASS = 'tl-icon-sm';

/** The style of a value with an icon: icon and text side by side. */
const WITH_ICON_SX = { display: 'inline-flex', alignItems: 'center', gap: 0.5 } as const;

/**
 * The weight of a value in a surrounding the design system emphasizes, e.g. the header row of a group in
 * a table: the one of the surrounding, not the regular one of the variant `body2`.
 */
const EMPHASIS_SX = { '.tl-type-body-strong &': { fontWeight: 'inherit' } } as const;

/** What stands between a value and its suffix: a non-breaking space keeps them on one line. */
const SUFFIX_SEPARATOR = '\u00A0';

/** The browsing context a link to a page opens its address in: a window of its own. */
const LINK_TARGET = '_blank';

/** The address of a link that runs an action instead of leading to an address. */
const ACTION_HREF = '#';

/** The relation of the page opened by a link to the page it is opened from: none. */
const LINK_REL = 'noopener noreferrer';

/**
 * The value of a color role: the part `Chip` of that role, holding icon and text. The chip is looked
 * up only for a value that has a role.
 */
function RolePill({ colorRole, icon, text }: { colorRole: ColorRole; icon?: string; text: string }) {
  const Chip = usePart('Chip');
  return <Chip colorRole={colorRole} icon={icon} label={text} />;
}

/**
 * Draws the part `FieldValue` ({@link FieldValuePartProps}) with Material UI: the text in a
 * `Typography` of the variant `body2`, in the weight of an emphasized surrounding
 * (`tl-type-body-strong`).
 *
 * <p>Mapping from the props: a single-line value → a `span` that does not wrap and ends with an
 * ellipsis (`noWrap`); href → a `Link` of the same variant opening the address in a window of its
 * own, or in the window of the page with sameWindow; onClick → a `Link` with the address `#`, which it
 * does not follow, running the action once also for a double click; both links are not draggable themselves, so that grabbing one drags the row or card around it;
 * icon → the icon ahead of the text; role (with a text) → the part `Chip` of that role holding
 * icon and text; multiline → a `div` with one block per line; preformatted → that `div` in the code
 * font of the design system, its lines not wrapped; action (of a multi-line value) → beside the
 * value at its top end, in a grid that gives it a column of its own, className then on the grid;
 * suffix (of a single-line value with a text) → after the text, separated by a non-breaking space.
 * id, className and the passed-through attributes → the drawn element.</p>
 */
const MuiFieldValueAdapter: React.FC<FieldValuePartProps> = ({
  id, text, href, sameWindow, multiline, preformatted, icon, onClick, colorRole, action, suffix, className, ...attributes
}) => {
  if (multiline) {
    const value = (
      <Typography id={id} component="div" variant="body2" sx={{ ...EMPHASIS_SX, ...(preformatted && PREFORMATTED_SX) }}
        className={action ? undefined : className} {...attributes}>
        {text.split('\n').map((line, index) => (
          <span key={index} style={LINE_STYLE}>{line === '' ? EMPTY_LINE : line}</span>
        ))}
      </Typography>
    );
    if (!action) return value;
    return (
      <Box sx={WITH_ACTION_SX} className={className}>
        {value}
        {action}
      </Box>
    );
  }
  const inChip = colorRole !== undefined && colorRole !== 'neutral' && text !== '';
  // A chip keeps its weight in every surrounding, as a pill of the design system does.
  const sx = inChip ? undefined : { ...EMPHASIS_SX, ...(icon && WITH_ICON_SX) };
  const content = inChip
    ? <RolePill colorRole={colorRole} icon={icon} text={text} />
    : (
      <>
        {icon && <ThemeIcon encoded={icon} className={ICON_CLASS} />}
        {text}
      </>
    );
  const withSuffix = suffix && text !== '' ? <>{content}{SUFFIX_SEPARATOR}{suffix}</> : content;
  if (href !== undefined) {
    // Only a page gets a window of its own: an e-mail to write or a number to call opens in another
    // application, and a window opened for it would stay empty.
    const ownWindow = !sameWindow && opensPage(href);
    return (
      <Link id={id} variant="body2" sx={sx} className={className} href={href} draggable={false}
        target={ownWindow ? LINK_TARGET : undefined} rel={ownWindow ? LINK_REL : undefined} {...attributes}>
        {withSuffix}
      </Link>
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
      <Link id={id} variant="body2" sx={sx} className={className} href={ACTION_HREF} draggable={false}
        onClick={handleClick} {...attributes}>
        {withSuffix}
      </Link>
    );
  }
  return (
    <Typography id={id} component="span" variant="body2" noWrap sx={sx} className={className} {...attributes}>
      {withSuffix}
    </Typography>
  );
};

export default MuiFieldValueAdapter;
