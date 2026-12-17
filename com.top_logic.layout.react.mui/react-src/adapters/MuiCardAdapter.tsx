import { React, ACTIVATABLE_CLASS, ACTIVATION_ACTION_CLASS } from 'tl-react-bridge';
import type { CardPartProps } from 'tl-react-bridge';
import Card, { cardClasses } from '@mui/material/Card';
import type { SxProps, Theme } from '@mui/material/styles';

/** The elevation of an elevated card, the one MUI gives a card by default. */
const ELEVATION = 1;

/** The elements around a repeated child: the item of a list, a column. */
const ITEM_CLASSES = ['tl-item', 'tl-columns__column'];

/** The card as the content of a selected item. */
const IN_SELECTED_ITEM = ITEM_CLASSES.map(name => `.${name}[aria-selected="true"] > &`).join(', ');

/** An element a click opens, while the pointer is on it and its action is enabled. */
const ACTIVATABLE_HOVER =
  `.${ACTIVATABLE_CLASS}:has(> .${ACTIVATION_ACTION_CLASS}:not(:disabled, [aria-disabled="true"])):hover`;

/** Anything inside a card, drawn by TopLogic or by MUI. */
const WITHIN_CARD = `:is(.tl-card, .${cardClasses.root}) *`;

/**
 * What the card of the design system does beyond its look, and the MUI `Card` does not:
 *
 * - It clips its content without being a scroll container (MUI: `hidden`). A column short of room
 *   therefore never squeezes the card below its content, unless the card fills (`tl-fill`).
 * - In a selected item it lets the surface of the item through, which it covers completely.
 * - The outermost card of an element a click opens shows the border of an interactive element while
 *   the pointer is on that element.
 */
const CARD_SX: SxProps<Theme> = {
  overflow: 'clip',
  [IN_SELECTED_ITEM]: { background: 'inherit' },
  [`${ACTIVATABLE_HOVER} &:not(${WITHIN_CARD})`]: { borderColor: 'var(--tl-border-interactive)' },
};

/**
 * Draws the part `Card` ({@link CardPartProps}) with the MUI `Card`.
 *
 * <p>Mapping from the props: not elevated → `variant="outlined"`; elevated → `variant="elevation"`
 * with the elevation of an MUI card; id, className, style, children and the passed-through attributes
 * → the card. The level is not used: the surface of a MUI card is the paper of the theme wherever it
 * lies.</p>
 */
const MuiCardAdapter: React.FC<CardPartProps> = ({
  level: _level, elevated, children, ...attributes
}) => (
  <Card
    variant={elevated ? 'elevation' : 'outlined'}
    elevation={elevated ? ELEVATION : undefined}
    sx={CARD_SX}
    {...attributes}
  >
    {children}
  </Card>
);

export default MuiCardAdapter;
