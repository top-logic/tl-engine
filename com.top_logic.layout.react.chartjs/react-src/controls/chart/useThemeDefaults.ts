// react-src/controls/chart/useThemeDefaults.ts
import { React, useTokenSwitch } from 'tl-react-bridge';
import type { Chart, Plugin } from 'chart.js';

/** The marks of the design system the series are coloured with: `--tl-category-1-mark` to `-8-mark`. */
const CATEGORIES = 8;

/**
 * The tokens of the color roles a dataset can name in its field `colorRole`, besides the categories: the ones whose
 * color stands out from the layer surface without any writing on it, as the mark of a series has to.
 */
const ROLE_TOKENS: Record<string, string> = {
  neutral: '--tl-text-helper',
  brand: '--tl-border-interactive',
  error: '--tl-status-error-text',
  warning: '--tl-status-warning-text',
  success: '--tl-status-success-text',
  info: '--tl-status-info-text',
};

/** The role of the grid lines. */
const GRID = '--tl-border-separator';

/** The role of the labels and tick marks. */
const TEXT = '--tl-text-secondary';

/**
 * The layer surface: behind the labels of a radial scale (what the ticks of a radar sit on, see {@link BACKDROP_ALPHA}),
 * and the seam between the segments of a ring, a pie, a polar area.
 */
const LAYER = '--tl-surface-layer';

/** The colours of the theme a chart paints with, as `#RRGGBB`, or `#RRGGBBAA` where the property says so; undefined where a token is not declared or not a colour. */
interface ThemeColors {
  /** The mark colours, one entry per category: the series index stays aligned with the category. */
  palette: (string | undefined)[];
  /** The colours of {@link ROLE_TOKENS} and of the categories, by the name of the role. */
  roles: Record<string, string | undefined>;
  /** The separator with its own alpha: thin lines, which may be translucent. */
  gridColor?: string;
  /** The separator without alpha: the series whose category has no readable colour. */
  neutralColor?: string;
  /** The secondary text with its own alpha. */
  textColor?: string;
  /** The layer surface with the alpha of {@link BACKDROP_ALPHA}: the backdrop of the tick labels of a radial scale. */
  backdropColor?: string;
  /** The layer surface as it is: the seam between the segments of a ring, a pie, a polar area. */
  layerColor?: string;
}

/** Alpha of the area under a line or a radar (when the server turns the fill on): the colour with a hex suffix. */
const AREA_ALPHA = '33';

/** Alpha of the backdrop of the tick labels of a radial scale (Chart.js draws it white at 75 % by default). */
const BACKDROP_ALPHA = 'bf';

const HEX = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i;
const RGB = /^rgba?\(\s*([\d.]+)[\s,]+([\d.]+)[\s,]+([\d.]+)\s*(?:[,/]\s*([\d.]+)(%?)\s*)?\)$/i;

/**
 * A token value as `#rrggbb` - the form the package declares its colours in, which takes a hex alpha suffix. A short hex
 * is expanded and an `rgb()` converted; any other value (no token, no colour, a hex with alpha) is `undefined`, and the
 * chart does not make a colour up.
 */
function toHex(value: string): string | undefined {
  const color = value.trim();
  const hex = HEX.exec(color);
  if (hex !== null) {
    const digits = hex[1].length === 3 ? hex[1].replace(/./g, ch => ch + ch) : hex[1];
    return '#' + digits.toLowerCase();
  }
  const rgb = RGB.exec(color);
  if (rgb !== null) {
    return '#' + [rgb[1], rgb[2], rgb[3]]
      .map(channel => Math.min(255, Math.round(Number(channel))).toString(16).padStart(2, '0'))
      .join('');
  }
  return undefined;
}

/** A token value as {@link toHex}, followed by the alpha of a translucent `rgb()`, for a colour that takes no suffix. */
function toHexWithAlpha(value: string): string | undefined {
  const color = toHex(value);
  const rgb = RGB.exec(value.trim());
  if (color === undefined || rgb === null || rgb[4] === undefined) {
    return color;
  }
  const alpha = Math.min(1, Number(rgb[4]) / (rgb[5] === '%' ? 100 : 1));
  return alpha === 1 ? color : color + Math.round(alpha * 255).toString(16).padStart(2, '0');
}

/** The colours of the theme, read from the custom properties at the document root as the browser computes them now. */
function readThemeColors(): ThemeColors {
  const root = getComputedStyle(document.documentElement);
  const read = (name: string) => toHex(root.getPropertyValue(name));
  const readTranslucent = (name: string) => toHexWithAlpha(root.getPropertyValue(name));
  const layer = read(LAYER);
  const palette = Array.from({ length: CATEGORIES }, (_, i) => read(`--tl-category-${i + 1}-mark`));
  const roles: ThemeColors['roles'] = {};
  for (const [role, token] of Object.entries(ROLE_TOKENS)) {
    roles[role] = read(token);
  }
  palette.forEach((color, i) => {
    roles[`category-${i + 1}`] = color;
  });
  return {
    palette,
    roles,
    gridColor: readTranslucent(GRID),
    neutralColor: read(GRID),
    textColor: readTranslucent(TEXT),
    backdropColor: layer === undefined ? undefined : layer + BACKDROP_ALPHA,
    layerColor: layer,
  };
}

const sameColors = (a: ThemeColors, b: ThemeColors) =>
  a.gridColor === b.gridColor && a.textColor === b.textColor && a.backdropColor === b.backdropColor
  && a.layerColor === b.layerColor
  && Object.keys(a.roles).every(role => a.roles[role] === b.roles[role]);

/**
 * Sets `group.key` of the options to the colour unless the options have a value there (a colour, or a scriptable
 * function) or the theme has no such colour. Nothing is written otherwise: a key set to `undefined` would replace the
 * default object of Chart.js when the config is merged.
 */
function paint(options: any, group: string, key: string, color: string | undefined): void {
  if (color !== undefined && options[group]?.[key] === undefined) {
    options[group] = { ...options[group], [key]: color };
  }
}

/**
 * Paints one scale of an update: `target` is the config Chart.js merged for the scale, with the colours it copied from
 * its global defaults; `server` is the scale of the same id in the config of the server. A colour the server set there -
 * a value or a scriptable function - stays; every other colour is the theme's, where the theme has one.
 */
function paintScale(target: any, server: any, radial: boolean, theme: ThemeColors): void {
  const { gridColor, textColor, backdropColor } = theme;
  const over = (group: string, key: string, color: string | undefined) => {
    if (color !== undefined && server?.[group]?.[key] === undefined) {
      (target[group] ??= {})[key] = color;
    }
  };
  over('grid', 'color', gridColor);
  over('border', 'color', gridColor);
  over('ticks', 'color', textColor);
  over('title', 'color', textColor);
  if (radial) {
    over('angleLines', 'color', gridColor);
    over('pointLabels', 'color', textColor);
    over('ticks', 'backdropColor', backdropColor);
  }
}

/** What a chart paints its scales with: the config of the server and the colours of the theme, as last rendered. */
interface Painting {
  config: any;
  theme: ThemeColors;
}

/**
 * The plugin of one chart that paints its scales, handed to that chart and never registered with Chart.js.
 *
 * Chart.js builds scales from the config and from the datasets (an axis id of its own), binds a dataset without an axis
 * id to the first scale of the axis, and copies the colours of grid, axis line, tick labels and titles from its global
 * defaults into every scale. The scales of the config are therefore left as the server sent them: the plugin paints
 * every scale Chart.js built once it has merged and built them (`beforeUpdate`), on each update - a new config, a
 * resize, a switch of the mode. Spokes, point labels and the backdrop of the tick labels go to a radial scale only.
 */
function scalePainter(painting: { current: Painting }): Plugin {
  return {
    id: 'tlThemeScales',
    beforeUpdate(chart: Chart) {
      const { config, theme } = painting.current;
      const merged = (chart.config.options as any)?.scales ?? {};
      for (const scale of Object.values(chart.scales)) {
        const target = merged[scale.id];
        if (target !== undefined) {
          paintScale(target, config?.options?.scales?.[scale.id], scale.axis === 'r', theme);
        }
      }
    },
  };
}

/**
 * Merges the colours of the theme into a Chart.js config: the series that have no colour of their own take the
 * marks of the theme in turn (the ninth series the first again) - or, if the dataset names a role in `colorRole`, the
 * colour of that role, see {@link ROLE_TOKENS} -, grid, axis lines, tick labels and titles of every
 * scale the separator and the secondary text, the legend, the title and the subtitle the secondary text. Bars and
 * segments are filled opaque in the colour of their series; the points of a line or a radar are filled in it as well,
 * the area under them (where the server turns `fill` on) takes it with 20 % alpha. Between the segments of a ring, a
 * pie and a polar area a seam of the layer surface stands (`borderColor`; none where the theme has no such colour).
 * Colours in the config - of a series, a scale, a plugin - take precedence. A mark that is not a readable colour gives
 * its series the neutral separator colour; it does not shift the others. Without any readable category nothing is coloured,
 * and the Colors plugin of Chart.js, which would make a palette up, is off unless the server turns it on.
 *
 * The scales of the config stay as the server sent them, so Chart.js builds the same scales as without the theme; the
 * returned config carries, under `plugins`, the plugin of this chart that paints them (see {@link scalePainter}). The
 * colours go into the config of this chart, never into `Chart.defaults`: several charts, in different themes, share a
 * page.
 */
export function useThemeDefaults(config: any): any {
  // Read when the control renders, and again when the mode or the theme switches: a canvas takes no `var()`.
  const theme = useTokenSwitch(readThemeColors, readThemeColors, sameColors);

  // react-chartjs-2 hands a chart its plugins once, when it creates it; the painter reads the latest config and theme
  // at each update the render causes.
  const painting = React.useRef<Painting>({ config, theme });
  React.useLayoutEffect(() => {
    painting.current = { config, theme };
  }, [config, theme]);
  const painter = React.useMemo(() => scalePainter(painting), []);

  return React.useMemo(() => {
    if (!config) return config;

    const { palette, roles, neutralColor, textColor, layerColor } = theme;
    const merged = { ...config };
    const data = merged.data ? { ...merged.data } : {};

    // Apply the marks to datasets that don't have explicit colors. A mark that is not a readable colour gives
    // its series or point the neutral separator colour, so it stays visibly uncategorised and the others keep their
    // index; with no readable category at all (no design system) nothing is made up.
    if (data.datasets && Object.values(roles).some(color => color !== undefined)) {
      // Each dataset is painted by its own type; the type of the chart is the default of a dataset without one.
      const PIE_TYPES = ['pie', 'doughnut', 'polarArea'];
      const LINE_TYPES = ['line', 'radar'];
      const categoryColor = (i: number) => palette[i % palette.length] ?? neutralColor;

      data.datasets = data.datasets.map((ds: any, i: number) => {
        const { colorRole, ...result } = ds;
        const roleColor = colorRole === undefined ? undefined : roles[colorRole];
        const type = ds.type ?? merged.type;
        // The seam between the segments, also where the server fills them: Chart.js draws it with `borderColor`
        // (`borderWidth` 2 by default), white without one.
        if (PIE_TYPES.includes(type) && !result.borderColor && layerColor !== undefined) {
          result.borderColor = layerColor;
        }
        if (!result.backgroundColor) {
          if (PIE_TYPES.includes(type) && roleColor === undefined) {
            // Pie/doughnut/polarArea: one color per data point.
            const dataLen = Array.isArray(result.data) ? result.data.length : 0;
            const points = Array.from({ length: dataLen }, (_, j) => categoryColor(j));
            // No colour at all for a point (no neutral colour either): the dataset is left alone, no array holds a gap.
            if (points.some(color => color === undefined)) return result;
            result.backgroundColor = points;
          } else {
            // Bar/line/etc.: one color per dataset.
            const color = roleColor ?? categoryColor(i);
            if (color === undefined) return result;
            if (LINE_TYPES.includes(type)) {
              // Line/radar: no fill by default; the area (where the server turns it on) is the colour at 20 %, the
              // points are filled in the colour itself.
              result.backgroundColor = color + AREA_ALPHA;
              if (result.pointBackgroundColor === undefined) {
                result.pointBackgroundColor = color;
              }
              if (result.fill === undefined) {
                result.fill = false;
              }
            } else {
              result.backgroundColor = color;
            }
            if (!result.borderColor) {
              result.borderColor = color;
            }
          }
        }
        return result;
      });
    }

    merged.data = data;
    merged.plugins = [painter];

    const options = { ...merged.options };

    // Labels of the legend follow the root option `color`; title, subtitle and the labels of the data points have their
    // own (the datalabels plugin falls back to the global default colour of Chart.js, not to the option of the chart).
    options.plugins = { ...options.plugins };
    if (textColor !== undefined) {
      options.color ??= textColor;
      paint(options.plugins, 'title', 'color', textColor);
      paint(options.plugins, 'subtitle', 'color', textColor);
      paint(options.plugins, 'datalabels', 'color', textColor);
    }
    // The Colors plugin of Chart.js paints series that have no colour with a palette of its own. TopLogic defines every
    // value of the design, no foreign palette: a series without a colour stays without one.
    options.plugins.colors = { ...options.plugins.colors, enabled: options.plugins.colors?.enabled ?? false };
    merged.options = options;
    return merged;
  }, [config, theme, painter]);
}
