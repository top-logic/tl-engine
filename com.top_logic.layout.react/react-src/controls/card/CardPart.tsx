import { React, cardSurfaceClass } from 'tl-react-bridge';
import type { CardPartProps } from 'tl-react-bridge';

/** The class of the card of the design system. */
const CARD_CLASS = 'tl-card';

/**
 * The TopLogic drawing of the part `Card` ({@link CardPartProps}): the card of the design system
 * (tl-card) with the surface of the level it lies on ({@link cardSurfaceClass}). An
 * {@link CardPartProps.elevated elevated} card draws like any other: a card lies in the page, only
 * what floats above it casts a shadow.
 */
const CardPart: React.FC<CardPartProps> = ({
  level, elevated: _elevated, className, children, ...attributes
}) => (
  <div className={[CARD_CLASS, cardSurfaceClass(level), className].filter(Boolean).join(' ')} {...attributes}>
    {children}
  </div>
);

export default CardPart;
