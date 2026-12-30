/**
 * What a navigation trail offers in the compact display class, where it shows only the way back: the design system lays
 * out the row a trail stands alone in from this mark, whichever component draws the trail.
 */

/** The attribute the design system reads {@link wayBackProps} from. */
export const WAY_BACK_ATTR = 'data-tl-way-back';

/** The trail leads back to the item before the last. */
const WAY_BACK_LINK = 'link';

/** The trail holds no item before the current one: in the compact display class it shows nothing. */
const WAY_BACK_NONE = 'none';

/**
 * Marks the root element of a navigation trail with what it leads back to, in every display class.
 *
 * @param itemCount The number of the items of the trail, the current one included.
 */
export function wayBackProps(itemCount: number): { [WAY_BACK_ATTR]: string } {
  return { [WAY_BACK_ATTR]: itemCount > 1 ? WAY_BACK_LINK : WAY_BACK_NONE };
}
