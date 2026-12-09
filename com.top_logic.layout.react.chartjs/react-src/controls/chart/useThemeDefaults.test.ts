import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useThemeDefaults } from './useThemeDefaults';

// The merge needs no rendering: the hooks of the bridge run as plain calls, the theme is read at once.
vi.mock('tl-react-bridge', () => ({
  React: {
    useRef: (value: unknown) => ({ current: value }),
    useLayoutEffect: () => undefined,
    useMemo: (create: () => unknown) => create(),
  },
  useTokenSwitch: (read: () => unknown) => read(),
}));

/** The layer surface of the theme in the test. */
const LAYER = '#202020';

/** The datasets of `config` after the theme is merged in. */
function themed(config: any): any[] {
  return useThemeDefaults(config).data.datasets;
}

describe('useThemeDefaults', () => {
  beforeEach(() => {
    const style = document.documentElement.style;
    style.setProperty('--tl-surface-layer', LAYER);
    style.setProperty('--tl-category-1-mark', '#112233');
    style.setProperty('--tl-category-2-mark', '#445566');
  });

  afterEach(() => {
    document.documentElement.removeAttribute('style');
  });

  it('draws the seam of a ring in the layer surface where the theme fills the segments', () => {
    const [ring] = themed({ type: 'doughnut', data: { datasets: [{ data: [1, 2] }] } });
    expect(ring.borderColor).toBe(LAYER);
  });

  it('draws the seam of a ring in the layer surface where the server fills the segments', () => {
    const [ring] = themed({ type: 'pie', data: { datasets: [{ data: [1, 2], backgroundColor: ['#ff0000', '#00ff00'] }] } });
    expect(ring.backgroundColor).toEqual(['#ff0000', '#00ff00']);
    expect(ring.borderColor).toBe(LAYER);
  });

  it('keeps the seam the server gives', () => {
    const [ring] = themed({ type: 'polarArea', data: { datasets: [{ data: [1], backgroundColor: ['#ff0000'], borderColor: '#000000' }] } });
    expect(ring.borderColor).toBe('#000000');
  });

  it('gives a bar filled by the server no seam', () => {
    const [bars] = themed({ type: 'bar', data: { datasets: [{ data: [1], backgroundColor: '#ff0000' }] } });
    expect(bars.borderColor).toBeUndefined();
  });
});
