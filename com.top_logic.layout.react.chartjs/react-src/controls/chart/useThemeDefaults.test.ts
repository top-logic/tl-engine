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
    style.setProperty('--tl-status-error-text', '#aa0000');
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

  it('colours a series in the role it names, the others by their position', () => {
    const [first, failed, third] = themed({
      type: 'bar',
      data: { datasets: [{ data: [1] }, { data: [1], colorRole: 'error' }, { data: [1], colorRole: 'category-2' }] },
    });
    expect(first.backgroundColor).toBe('#112233');
    expect(failed.backgroundColor).toBe('#aa0000');
    expect(failed.borderColor).toBe('#aa0000');
    expect(failed.colorRole).toBeUndefined();
    expect(third.backgroundColor).toBe('#445566');
  });

  it('draws the area under a line in the translucent colour of its role', () => {
    const [line] = themed({ type: 'line', data: { datasets: [{ data: [1], colorRole: 'error' }] } });
    expect(line.backgroundColor).toBe('#aa000033');
    expect(line.pointBackgroundColor).toBe('#aa0000');
  });

  it('colours a series by its position where the theme has no colour for its role', () => {
    const [unknown, undeclared] = themed({
      type: 'bar',
      data: { datasets: [{ data: [1], colorRole: 'nonsense' }, { data: [1], colorRole: 'success' }] },
    });
    expect(unknown.backgroundColor).toBe('#112233');
    expect(undeclared.backgroundColor).toBe('#445566');
  });

  it('keeps the colour the server gives beside a role', () => {
    const [bars] = themed({ type: 'bar', data: { datasets: [{ data: [1], backgroundColor: '#ff0000', colorRole: 'error' }] } });
    expect(bars.backgroundColor).toBe('#ff0000');
  });

  it('keeps the alpha of a translucent separator and text', () => {
    const style = document.documentElement.style;
    style.setProperty('--tl-border-separator', 'rgba(0, 0, 0, 0.12)');
    style.setProperty('--tl-text-secondary', 'rgb(255 255 255 / 60%)');

    const config = useThemeDefaults({ type: 'line', data: { datasets: [{ data: [1] }] } });
    expect(config.options.color).toBe('#ffffff99');

    const scale: any = { id: 'y', axis: 'y' };
    const options: any = { scales: { y: {} } };
    config.plugins[0].beforeUpdate({ config: { options }, scales: { y: scale } });
    expect(options.scales.y.grid.color).toBe('#0000001f');
    expect(options.scales.y.ticks.color).toBe('#ffffff99');
  });

  it('gives a series without a readable colour the separator without its alpha', () => {
    const style = document.documentElement.style;
    style.setProperty('--tl-border-separator', 'rgba(0, 0, 0, 0.12)');
    style.removeProperty('--tl-category-1-mark');

    const [line] = themed({ type: 'line', data: { datasets: [{ data: [1] }] } });
    expect(line.borderColor).toBe('#000000');
    expect(line.backgroundColor).toBe('#00000033');
  });
});
