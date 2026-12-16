/**
 * The size of the browser window, for surfaces sized against it: a window, a docked panel.
 */
import { useEffect, useState } from 'react';

/** A size in pixels. */
export interface ViewportSize {
  width: number;
  height: number;
}

/** The size of the browser window along each axis, as the design tokens give it. */
const VIEWPORT_TOKEN = {
  width: 'var(--tl-size-viewport-width)',
  height: 'var(--tl-size-viewport-height)',
};

/**
 * The CSS value of a configured size of a surface: a size in percent is a share of the browser window
 * (the token `--tl-size-viewport-width` or `--tl-size-viewport-height`), any other size is used as it
 * is. The percentage cannot be left to CSS, which would relate it to the box the surface is placed in.
 *
 * @param size A size as the server writes a `DisplayDimension`, e.g. `500px` or `80%`.
 * @param axis The axis the size is taken along.
 */
export function viewportLength(size: string, axis: 'width' | 'height'): string {
  if (!size.endsWith('%')) {
    return size;
  }
  return `calc(${VIEWPORT_TOKEN[axis]} * ${parseFloat(size) / 100})`;
}

/** The size of the browser window now; without one (a render to markup) unlimited. */
function currentViewport(): ViewportSize {
  if (typeof window === 'undefined') {
    return { width: Infinity, height: Infinity };
  }
  return { width: window.innerWidth, height: window.innerHeight };
}

/** The size of the browser window, updated when the browser window is resized. */
export function useViewportSize(): ViewportSize {
  const [size, setSize] = useState(currentViewport);
  useEffect(() => {
    const update = () => setSize(currentViewport());
    window.addEventListener('resize', update);
    return () => window.removeEventListener('resize', update);
  }, []);
  return size;
}
