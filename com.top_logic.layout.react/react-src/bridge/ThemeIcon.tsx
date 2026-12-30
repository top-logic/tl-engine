import React from 'react';
import type { ButtonStateJson } from '../state/control-state';

/** Prefix of an encoded image that embeds its image data as data URI. */
const DATA_URI_PREFIX = 'data:';

/**
 * Renders a theme image from its encoded form as an {@code <i>} or {@code <img>} element.
 *
 * <p>The encoded form is what a control sends for an image in its state, e.g.
 * {@link ButtonStateJson.image}; the server writes it with {@code ReactImages.encode()}. A component that renders a control's state with a component library
 * passes the element this renders to the library, e.g. as the icon of a library button.</p>
 *
 * <p>The glyph is decorative and hidden from assistive technology; whoever needs a name puts it on
 * the element around the icon. The size is a class ({@code tl-icon-sm} etc., design system), never an
 * inline width - an {@code <img>} carrying a size class is a square of that size. The image is not
 * draggable itself, so that grabbing the icon drags the row or card around it.</p>
 *
 * <p>Supported encoded formats:</p>
 * <ul>
 *   <li>{@code css:fa-solid fa-home} — icon font (monochrome)</li>
 *   <li>{@code colored:fa-solid fa-star} — icon font (colored variant)</li>
 *   <li>{@code /app/themes/core/icons/edit.png} — the URL of an image file, context path and theme
 *       included, as the server sends it for display</li>
 *   <li>{@code data:image/png;base64,...} — image data embedded as data URI, as the server sends an
 *       image stored in the model</li>
 *   <li>{@code none} — the invisible image, which renders nothing at all</li>
 * </ul>
 */
export function ThemeIcon({ encoded, className }: { encoded?: string; className?: string }) {
  if (!encoded || encoded === 'none') {
    // The invisible image occupies no space: an element carrying an icon class that draws nothing
    // still takes the width of an icon, which indents whatever it sits beside.
    return null;
  }
  if (encoded.startsWith('css:')) {
    const cssClass = encoded.substring(4);
    return <i className={cssClass + (className ? ' ' + className : '')} aria-hidden="true" />;
  }
  if (encoded.startsWith('colored:')) {
    const cssClass = encoded.substring(8);
    return <i className={cssClass + (className ? ' ' + className : '')} aria-hidden="true" />;
  }
  if (encoded.startsWith('/') || encoded.startsWith(DATA_URI_PREFIX)) {
    return <img src={encoded} alt="" className={className} draggable={false} />;
  }
  // Fallback: try as CSS class
  return <i className={encoded + (className ? ' ' + className : '')} aria-hidden="true" />;
}
