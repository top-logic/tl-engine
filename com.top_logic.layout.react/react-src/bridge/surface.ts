import React, { createContext, useContext } from 'react';

/**
 * Where a component is drawn, and how far an inset placed there keeps its content from the border.
 *
 * <p>A surface of the page - a panel, a card, an accordion - and a surface floating above it - a window, a drawer -
 * tell the components inside. A card takes its surface from the level: on the page the layer, inside a surface the
 * nested step, on a floating surface that surface's own (the nested step would lie below it in the dark mode and
 * sink in). An inset takes its padding from the inset kind. Outside any surface both are the page's.</p>
 */
export type SurfaceLevel = 'base' | 'layer' | 'overlay';

/** The place an inset stands in, which decides how far it keeps its content from the border: the page or a panel. */
export type InsetKind = 'page' | 'panel';

/** How far an inset keeps its content from the border: as its place wants it, or with less space above and below. */
export type InsetSize = 'default' | 'compact';

/** The surface a component is drawn on. */
export interface Surface {
  level: SurfaceLevel;
  inset: InsetKind;
}

const PAGE: Surface = { level: 'base', inset: 'page' };

const SurfaceContext = createContext<Surface>(PAGE);

/** Gives the components inside the surface they are drawn on. The value should keep its identity across renders. */
export function SurfaceProvider({ value, children }: React.PropsWithChildren<{ value: Surface }>) {
  return React.createElement(SurfaceContext.Provider, { value }, children);
}

/** The surface around the rendered component; the page outside any. */
export function useSurface(): Surface {
  return useContext(SurfaceContext);
}

/**
 * The level inside a component that paints a surface - a card, an accordion, a panel drawn as a card. On a floating
 * surface the content stays on that surface's level: the nested step would lie below it in the dark mode and sink in.
 */
export function paintedLevel(outer: SurfaceLevel): SurfaceLevel {
  return outer === 'overlay' ? 'overlay' : 'layer';
}

/**
 * What a panel tells the components inside. Only what paints a surface raises the level: a panel drawn as a card
 * does, a plain panel paints none and passes on the level it lies on. Its insets are those of a panel, drawn as a card or not.
 */
export function panelSurface(outer: Surface, card: boolean): Surface {
  return { level: card ? paintedLevel(outer.level) : outer.level, inset: 'panel' };
}

/** The class giving a card the surface of its level: none on the page. */
export function cardSurfaceClass(level: SurfaceLevel): string | undefined {
  if (level === 'layer') {
    return 'tl-card--nested';
  }
  if (level === 'overlay') {
    return 'tl-card--overlay';
  }
  return undefined;
}

/** The class giving an inset its padding: that of the compact size, else that of its surface - none on the page. */
export function insetClass(inset: InsetKind, size: InsetSize = 'default'): string | undefined {
  if (size === 'compact') {
    return 'tl-inset--compact';
  }
  return inset === 'page' ? undefined : `tl-inset--${inset}`;
}
