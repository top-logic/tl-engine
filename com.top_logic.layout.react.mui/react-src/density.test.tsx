// The MUI components in the densities of the design system: normal keeps the metrics of the theme,
// compact takes the metrics of the tokens, switched by data-tl-density without a new rendering.

import { describe, it, expect, afterEach } from 'vitest';
import { cleanup, render } from '@testing-library/react';
import { React } from 'tl-react-bridge';
import type { ThemeOptions } from '@mui/material/styles';
import Autocomplete from '@mui/material/Autocomplete';
import Button from '@mui/material/Button';
import Checkbox from '@mui/material/Checkbox';
import Chip from '@mui/material/Chip';
import FormControlLabel from '@mui/material/FormControlLabel';
import FormLabel from '@mui/material/FormLabel';
import FormHelperText from '@mui/material/FormHelperText';
import InputAdornment from '@mui/material/InputAdornment';
import Typography from '@mui/material/Typography';
import AppBar from '@mui/material/AppBar';
import Toolbar from '@mui/material/Toolbar';
import Avatar from '@mui/material/Avatar';
import IconButton from '@mui/material/IconButton';
import List from '@mui/material/List';
import ListItemButton from '@mui/material/ListItemButton';
import ListItemText from '@mui/material/ListItemText';
import MenuItem from '@mui/material/MenuItem';
import MenuList from '@mui/material/MenuList';
import Radio from '@mui/material/Radio';
import Switch from '@mui/material/Switch';
import Tab from '@mui/material/Tab';
import Tabs from '@mui/material/Tabs';
import TextField from '@mui/material/TextField';
import ToggleButton from '@mui/material/ToggleButton';
import { DatePicker } from '@mui/x-date-pickers/DatePicker';
import { TimePicker } from '@mui/x-date-pickers/TimePicker';
import { DateTimePicker } from '@mui/x-date-pickers/DateTimePicker';
import { createMuiRoot, createPageThemes } from './MuiRoot';
import { COMPACT_METRICS, COMPACT_SELECTOR } from './density';
import { DENSITY_ATTRIBUTE, DENSITY_ROLES, NORMAL_DENSITY_SELECTOR, themeStylesheet } from './themeProperties';
import PRIMITIVES from '../../tl-design-system/src/primitives.json';
import TOKENS from '../../tl-design-system/src/tokens.json';
import { createTheme } from '@mui/material/styles';
import { styleRules } from './adapters/wire-test-support';

/** The body text of the density in effect. */
const BODY = 'var(--tl-font-size-body)';

/** The line height of the body text of the density in effect, relative to its size. */
const LINE = 'var(--tl-font-line-height-body)';

/** The height of a line of body text. */
const LINE_HEIGHT = 'calc(var(--tl-font-size-body) * var(--tl-font-line-height-body))';

/** The padding above and below a line of body text in a control. */
const TEXT_PAD = `calc((var(--tl-size-control) - ${LINE_HEIGHT}) / 2)`;

/** The marker of a rule of the compact density in a selector. */
const COMPACT_MARK = `[${DENSITY_ATTRIBUTE}="compact"]`;

afterEach(() => {
  cleanup();
  document.documentElement.removeAttribute(DENSITY_ATTRIBUTE);
});

/** Renders the given content in the MUI root of the given theme options. */
function mount(content: React.ReactNode, options: ThemeOptions = {}) {
  const Root = createMuiRoot(createPageThemes(options));
  return render(<Root>{content}</Root>);
}

/** The first element of the page matching the given selector. */
function find(selector: string): HTMLElement {
  const element = document.querySelector<HTMLElement>(selector);
  expect(element, selector).not.toBeNull();
  return element!;
}

/**
 * The style rules matching the given element, in the order of the page. A selector the selector
 * engine of jsdom does not know (a vendor pseudo element of MUI) matches nothing.
 */
function matching(element: Element): CSSStyleRule[] {
  return styleRules().filter(rule => {
    try {
      return element.matches(rule.selectorText);
    } catch {
      return false;
    }
  });
}

/** The values the rules of the compact density matching the given element give the given property. */
function compactValues(element: Element, property: string): string[] {
  return matching(element)
    .filter(rule => rule.selectorText.includes(COMPACT_MARK))
    .map(rule => rule.style.getPropertyValue(property))
    .filter(Boolean);
}

/** The values the rules of the theme (not of a density) matching the given element give the given property. */
function themeValues(element: Element, property: string): string[] {
  return matching(element)
    .filter(rule => !rule.selectorText.includes(COMPACT_MARK))
    .map(rule => rule.style.getPropertyValue(property))
    .filter(Boolean);
}

/** Sets the density of the page, as the page script does. */
function setDensity(density: 'normal' | 'compact') {
  document.documentElement.setAttribute(DENSITY_ATTRIBUTE, density);
}

/**
 * Checks an element of a mounted component in both densities: in the normal density no rule of the
 * compact density applies to it and the theme still gives it the given metrics of MUI; in the
 * compact density it gets the given metrics in tokens.
 */
function expectMetrics(selector: string, normal: Record<string, string>, compact: Record<string, string>) {
  setDensity('normal');
  const element = find(selector);
  expect(matching(element).filter(rule => rule.selectorText.includes(COMPACT_MARK)), selector).toEqual([]);
  for (const [property, value] of Object.entries(normal)) {
    expect(themeValues(element, property), `${selector} ${property} (normal)`).toContain(value);
  }
  setDensity('compact');
  for (const [property, value] of Object.entries(compact)) {
    expect(compactValues(element, property), `${selector} ${property} (compact)`).toContain(value);
  }
}

describe('the compact selector', () => {
  it('applies below the nearest density being compact, not below a normal one inside it', () => {
    mount(<Button>Save</Button>);
    const button = find('.MuiButton-root');

    expect(compactValues(button, 'min-height')).toEqual([]);
    setDensity('compact');
    expect(compactValues(button, 'min-height')).toEqual(['var(--tl-size-control)']);

    // A part of the page naming the normal density keeps the components normal.
    cleanup();
    const host = document.createElement('div');
    host.setAttribute(DENSITY_ATTRIBUTE, 'normal');
    document.body.appendChild(host);
    const Root = createMuiRoot(createPageThemes({}));
    render(<Root><Button>Save</Button></Root>, { container: host });
    expect(compactValues(find('.MuiButton-root'), 'min-height')).toEqual([]);
    host.remove();
  });

  it('names the compact density in a :where(), as specific as the root alone', () => {
    expect(COMPACT_SELECTOR.startsWith(`*:where(${COMPACT_MARK}) &:not(:where(`)).toBe(true);
  });

  it('is given for every component of the table', () => {
    const options = createPageThemes({}).en.components as Record<string, { styleOverrides?: Record<string, unknown> }>;
    for (const [name, slots] of Object.entries(COMPACT_METRICS)) {
      for (const slot of Object.keys(slots)) {
        expect(options[name]?.styleOverrides?.[slot], `${name} ${slot}`).toBeDefined();
      }
    }
  });
});

describe('the metrics of the MUI components per density', () => {
  it('a text field', () => {
    mount(<TextField size="small" defaultValue="Text" />);
    expectMetrics('.MuiOutlinedInput-input', { padding: '8.5px 14px' }, {
      'padding-block': TEXT_PAD, 'padding-left': 'var(--tl-space-control-x)', height: LINE_HEIGHT,
    });
    expectMetrics('.MuiInputBase-root', {}, { 'font-size': BODY, 'line-height': LINE });
  });

  it('a text area', () => {
    mount(<TextField size="small" multiline defaultValue="Text" />);
    expectMetrics('.MuiInputBase-root', { padding: '8.5px 14px' }, {
      'padding-block': TEXT_PAD, 'padding-inline': 'var(--tl-space-control-x)',
    });
    const area = find('textarea.MuiInputBase-input');
    expect(compactValues(area, 'height')).toEqual([]);
    expect(compactValues(area, 'padding-block')).toEqual([]);
  });

  it('a selection', () => {
    mount(<TextField select size="small" value="a"><MenuItem value="a">A</MenuItem></TextField>);
    expectMetrics('.MuiSelect-select', { 'min-height': '1.4375em' }, { 'min-height': LINE_HEIGHT, 'padding-block': TEXT_PAD });
    expect(compactValues(find('.MuiSelect-select'), 'padding-right')).toEqual([]);
  });

  it('a selection with chips', () => {
    mount(<Autocomplete multiple size="small" options={['a', 'b']} defaultValue={['a']}
      renderInput={params => <TextField {...params} />} />);
    expectMetrics('.MuiAutocomplete-inputRoot', { 'padding-top': '6px' }, { 'padding-top': '0', 'padding-bottom': '0' });
    expectMetrics('.MuiAutocomplete-input', { padding: '2.5px 4px 2.5px 8px' }, { 'padding-block': TEXT_PAD });
    expectMetrics('.MuiAutocomplete-tag', {}, {
      'margin-block': 'calc((var(--tl-size-control) - var(--tl-size-control-sm)) / 2)',
    });
    expectMetrics('.MuiChip-root', { height: '24px' }, { height: 'var(--tl-size-control-sm)' });
  });

  it('the options of a selection', () => {
    mount(<Autocomplete open size="small" options={['a', 'b']} renderInput={params => <TextField {...params} />} />);
    expectMetrics('.MuiAutocomplete-option', { 'min-height': '48px', 'padding-top': '6px' }, {
      'min-height': 'var(--tl-size-row)', 'padding-block': '0', 'font-size': BODY, 'line-height': LINE,
    });
  });

  it('the segments of a date, a time and a date with time', () => {
    for (const field of [<DatePicker key="d" slotProps={{ textField: { size: 'small' } }} />,
      <TimePicker key="t" slotProps={{ textField: { size: 'small' } }} />,
      <DateTimePicker key="dt" slotProps={{ textField: { size: 'small' } }} />]) {
      mount(field);
      expectMetrics('.MuiPickersSectionList-section', { 'line-height': '1.4375em' }, { 'line-height': LINE });
      expectMetrics('.MuiPickersSectionList-sectionContent', { 'line-height': '1.4375em' }, { 'line-height': LINE });
      cleanup();
      document.documentElement.removeAttribute(DENSITY_ATTRIBUTE);
    }
  });

  it('a date field', () => {
    mount(<DatePicker slotProps={{ textField: { size: 'small' } }} />);
    expectMetrics('.MuiPickersInputBase-root', {}, { 'font-size': BODY, 'line-height': LINE });
    expectMetrics('.MuiPickersInputBase-sectionsContainer', { padding: '8.5px 0' }, { 'padding-block': TEXT_PAD });
    expectMetrics('.MuiPickersOutlinedInput-root', { padding: '0 14px' }, { 'padding-inline': 'var(--tl-space-control-x)' });
  });

  it('the labels of a field and of a box', () => {
    mount(<><FormLabel>Name</FormLabel><FormControlLabel control={<Checkbox />} label="Done" /></>);
    expectMetrics('.MuiFormLabel-root', {}, { 'font-size': BODY, 'line-height': LINE });
    expectMetrics('.MuiFormControlLabel-root', { 'margin-left': '-11px' }, {
      'margin-left': 'calc((var(--tl-size-icon-md) - var(--tl-size-control)) / 2 - var(--tl-size-icon-md) / 8)',
    });
    expectMetrics('.MuiFormControlLabel-label', {}, { 'font-size': BODY, 'line-height': LINE });
  });

  it('a button and a small one', () => {
    mount(<><Button className="medium">Save</Button><Button size="small" className="small">Save</Button></>);
    expectMetrics('.medium', { padding: '6px 8px' }, {
      'min-height': 'var(--tl-size-control)', 'padding-block': '0', 'padding-inline': 'var(--tl-space-control-x)',
      'font-size': BODY, 'line-height': LINE,
    });
    expectMetrics('.small', { padding: '4px 5px' }, { 'min-height': 'var(--tl-size-control-sm)' });
  });

  it('an icon button and a small one', () => {
    mount(<><IconButton className="medium" aria-label="a">x</IconButton>
      <IconButton size="small" className="small" aria-label="b">x</IconButton></>);
    expectMetrics('.medium', { padding: '8px' }, { width: 'var(--tl-size-control)', height: 'var(--tl-size-control)', padding: '0' });
    expectMetrics('.small', { padding: '5px' }, { width: 'var(--tl-size-control-sm)', height: 'var(--tl-size-control-sm)' });
  });

  it('a toggle button', () => {
    mount(<ToggleButton value="v" size="small">Bold</ToggleButton>);
    expectMetrics('.MuiToggleButton-root', { padding: '7px' }, {
      height: 'var(--tl-size-control-sm)', 'padding-block': '0', 'font-size': BODY,
    });
  });

  it('a box, a radio button and a switch', () => {
    mount(<><Checkbox className="box" /><Checkbox size="small" className="small-box" /><Radio className="radio" />
      <Switch className="switch" /></>);
    expectMetrics('.box', { padding: '9px' }, { padding: 'calc((var(--tl-size-control) - var(--tl-size-icon-md)) / 2)' });
    expectMetrics('.small-box', { padding: '9px' }, {
      padding: 'calc((var(--tl-size-control-sm) - var(--tl-size-icon-sm)) / 2)',
    });
    expectMetrics('.radio', { padding: '9px' }, { padding: 'calc((var(--tl-size-control) - var(--tl-size-icon-md)) / 2)' });
    expectMetrics('.switch', { width: '58px', height: '38px' }, {
      width: 'calc(var(--tl-size-control) + var(--tl-size-icon-sm))', height: 'var(--tl-size-control)',
    });
    expectMetrics('.switch .MuiSwitch-thumb', { width: '20px' }, { width: 'var(--tl-size-icon-sm)' });
  });

  it('a row of tabs', () => {
    mount(<Tabs value={0}><Tab label="One" /></Tabs>);
    expectMetrics('.MuiTabs-root', { 'min-height': '48px' }, { 'min-height': 'var(--tl-size-bar)' });
    expectMetrics('.MuiTab-root', { 'min-height': '48px' }, {
      'min-height': 'var(--tl-size-bar)', 'padding-block': '0', 'font-size': BODY, 'line-height': LINE,
    });
  });

  it('the entries of a menu and of a list', () => {
    mount(<><MenuList><MenuItem>Open</MenuItem></MenuList>
      <List dense><ListItemButton><ListItemText primary="Entry" /></ListItemButton></List></>);
    expectMetrics('.MuiMenuItem-root', { 'min-height': '48px' }, {
      'min-height': 'var(--tl-size-row)', 'padding-block': '0', 'font-size': BODY,
    });
    expectMetrics('.MuiListItemButton-root', { 'padding-top': '4px' }, {
      'min-height': 'var(--tl-size-row)', 'padding-block': '0',
    });
    expectMetrics('.MuiListItemText-root', {}, { 'margin-block': '0' });
    expectMetrics('.MuiListItemText-primary', {}, { 'font-size': BODY, 'line-height': LINE });
  });

  it('a button in a field, within its border', () => {
    mount(<TextField size="small" slotProps={{ input: { endAdornment:
      <InputAdornment position="end"><IconButton edge="end" aria-label="open">x</IconButton></InputAdornment> } }} />);
    expectMetrics('.MuiInputAdornment-root .MuiIconButton-root', { 'margin-right': '-12px' }, {
      width: 'var(--tl-size-control-sm)', height: 'var(--tl-size-control-sm)', 'margin-right': '0',
      'font-size': 'var(--tl-size-icon-sm)',
    });
  });

  it('the help text of a field', () => {
    mount(<FormHelperText>Hint</FormHelperText>);
    expectMetrics('.MuiFormHelperText-root', { 'line-height': '1.66' }, { 'line-height': 'var(--tl-font-line-height-label)' });
  });

  it('the text of a value', () => {
    mount(<Typography variant="body2">Value</Typography>);
    expectMetrics('.MuiTypography-body2', { 'font-size': '0.875rem' }, { 'font-size': BODY, 'line-height': LINE });
  });

  it('the bar of the application and the avatar of its account button', () => {
    mount(<AppBar position="static"><Toolbar><Button><Avatar data-size="medium">AL</Avatar></Button></Toolbar></AppBar>);
    expectMetrics('.MuiToolbar-root', {}, { 'min-height': 'var(--tl-size-shell-bar)' });
    expectMetrics('.MuiAvatar-root', { width: '40px' }, { width: 'var(--tl-size-control-sm)', height: 'var(--tl-size-control-sm)' });
  });

  it('a chip and a small one', () => {
    mount(<><Chip label="A" className="medium" /><Chip label="B" size="small" className="small" /></>);
    expectMetrics('.medium', { height: '32px' }, { height: 'var(--tl-size-control)' });
    expectMetrics('.small', { height: '24px' }, { height: 'var(--tl-size-control-sm)' });
  });
});

describe('the style overrides of an application theme', () => {
  it('keep a size of the theme in the normal density and give one in the compact density', () => {
    mount(<Button>Save</Button>, {
      components: {
        MuiButton: {
          styleOverrides: {
            root: { minHeight: '50px', [COMPACT_SELECTOR]: { minHeight: '30px' } },
          },
        },
      },
    });
    const button = find('.MuiButton-root');

    setDensity('normal');
    expect(themeValues(button, 'min-height')).toContain('50px');
    setDensity('compact');
    const values = compactValues(button, 'min-height');
    expect(values).toEqual(['var(--tl-size-control)', '30px']);
  });
});

/** The values of the tokens of the design system in the given density, by custom property. */
function tokenValues(density: 'normal' | 'compact'): Record<string, string> {
  const groups = Object.entries(PRIMITIVES as Record<string, unknown>).filter(([key]) => !key.startsWith('_'))
    .map(([, group]) => group as Record<string, string>);
  const primitive: Record<string, string> = Object.assign({}, ...groups);
  const result: Record<string, string> = {};
  for (const [name, value] of Object.entries(primitive)) {
    result[`--tl-${name}`] = value;
  }
  const tokens = TOKENS as unknown as Record<string, Record<string, unknown>>;
  const roles = { ...tokens.measure, ...(tokens.density[density] as Record<string, unknown>) };
  for (const [name, value] of Object.entries(roles)) {
    if (name.startsWith('_') || typeof value !== 'string') continue;
    const ref = /^\{([a-z0-9-]+)\}$/.exec(value);
    result[`--tl-${name}`] = ref ? primitive[ref[1]] : value;
  }
  return result;
}

/** The px of a rem and of an em (the body text of the compact density) in {@link evaluate}. */
const REM_PX = 16;
const EM_PX = 13;

/**
 * Evaluates a CSS value of tokens with every length scaled by the given factor: a value that is a
 * length scales with it, a number (a ratio) does not, and an invalid sum of a length and a number
 * does neither.
 */
function evaluate(value: string, tokens: Record<string, string>, scale: number): number {
  let expression = value;
  for (let depth = 0; expression.includes('var('); depth++) {
    expect(depth, value).toBeLessThan(10);
    expression = expression.replace(/var\((--[\w-]+)\)/g, (_, name: string) => {
      expect(tokens[name], `${name} in ${value}`).toBeDefined();
      return `(${tokens[name]})`;
    });
  }
  const arithmetic = expression.replace(/calc\(/g, '(').replace(/(-?\d*\.?\d+)(px|rem|em)?/g, (_, n: string, unit?: string) => {
    const number = parseFloat(n);
    return String(unit === 'px' ? number * scale : unit === 'rem' ? number * REM_PX * scale : unit === 'em' ? number * EM_PX * scale : number);
  });
  expect(arithmetic, value).toMatch(/^[\d\s.+\-*/()]+$/);
  return Function(`return (${arithmetic});`)() as number;
}

/** Whether the given value is a length: it scales with the lengths it is computed from. */
function isLength(value: string, tokens: Record<string, string>): boolean {
  const one = evaluate(value, tokens, 1);
  const two = evaluate(value, tokens, 2);
  return Number.isFinite(one) && Math.abs(two - 2 * one) < 1e-6;
}

/** The CSS properties whose value is a number relative to the font size, not a length. */
const RATIO_PROPERTIES = new Set(['lineHeight']);

/** The declarations of a style object with a value of tokens, with their property names. */
function tokenDeclarations(style: object): [string, string][] {
  return Object.entries(style).flatMap(([key, value]): [string, string][] => {
    if (value !== null && typeof value === 'object') return tokenDeclarations(value);
    return typeof value === 'string' && value.includes('var(') && key !== 'transform' ? [[key, value]] : [];
  });
}

describe('the types of the tokens the compact metrics compute with', () => {
  const compact = tokenValues('compact');

  it('give every metric a length, and every line height a ratio', () => {
    for (const [name, slots] of Object.entries(COMPACT_METRICS)) {
      for (const [property, value] of tokenDeclarations(slots)) {
        if (RATIO_PROPERTIES.has(property)) {
          expect(isLength(value, compact), `${name} ${property}: ${value} is a ratio`).toBe(false);
          expect(evaluate(value, compact, 1), `${name} ${property}: ${value}`).toBeGreaterThan(0);
        } else {
          expect(isLength(value, compact), `${name} ${property}: ${value} is a length`).toBe(true);
        }
      }
    }
  });

  it('make a line of body text 16 px and a field 24 px high', () => {
    expect(evaluate(TEXT_PAD, compact, 1)).toBeCloseTo(4, 1);
    expect(evaluate(LINE_HEIGHT, compact, 1)).toBeCloseTo(16, 1);
  });

  it('are not given another type by the stylesheet of the MUI theme', () => {
    for (const theme of [createTheme({ cssVariables: true }), createTheme({ typography: { fontSize: 14, body2: { fontSize: 14 } } })]) {
      const css = themeStylesheet(theme);
      expect(css).not.toContain('--tl-font-line-height-');
      const normal = css.slice(css.indexOf(`${NORMAL_DENSITY_SELECTOR} {`));
      for (const role of DENSITY_ROLES) {
        const value = new RegExp(`${role}: ([^;]+);`).exec(normal)![1];
        expect(isLength(value, compact), `${role}: ${value}`).toBe(true);
      }
    }
  });
});
