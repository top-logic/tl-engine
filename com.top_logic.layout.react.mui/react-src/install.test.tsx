// The installation of Material UI on the page: the adapters of the parts and components it registers, the theme the MUI
// components render with, the styling properties of the TopLogic components.

import React from 'react';
import { describe, it, expect, vi, beforeAll, beforeEach, afterEach } from 'vitest';
import { act, cleanup, render, screen } from '@testing-library/react';
import { CSS_LAYER, STYLE_ELEMENT_ID, DS, MODE_ATTRIBUTE } from './themeProperties';

vi.mock('tl-react-bridge', async importOriginal => ({
  ...await importOriginal<typeof import('tl-react-bridge')>(),
  replace: vi.fn(),
  replacePart: vi.fn(),
  registerRootWrapper: vi.fn(),
}));

/** The primary color of the theme the tests install. */
const PRIMARY = '#123456';

/** The primary color of the dark scheme of the theme with two schemes. */
const DARK_PRIMARY = '#abcdef';

/** The options of a theme with a light and a dark color scheme. */
const TWO_SCHEMES = {
  cssVariables: { cssVarPrefix: 'app' },
  colorSchemes: {
    light: { palette: { primary: { main: PRIMARY } } },
    dark: { palette: { primary: { main: DARK_PRIMARY } } },
  },
};

/**
 * The module under test, the bridge it registers with and the MUI theme hook, loaded afresh for each
 * test: {@link installMui} runs once per page, i.e. once per instance of the module.
 */
async function load() {
  vi.resetModules();
  const install = await import('./install');
  const bridge = await import('tl-react-bridge');
  const { useTheme, useColorScheme } = await import('@mui/material/styles');
  return {
    ...install,
    replace: vi.mocked(bridge.replace),
    replacePart: vi.mocked(bridge.replacePart),
    registerRootWrapper: vi.mocked(bridge.registerRootWrapper),
    useTheme,
    useColorScheme,
  };
}

/**
 * Installs Material UI with the given theme and renders a root wrapper around a probe showing the
 * mode of the MUI color scheme context.
 */
async function renderModeProbe(theme: object) {
  const { installMui, registerRootWrapper, useColorScheme } = await load();
  installMui({ theme, replace: [] });
  const Root = registerRootWrapper.mock.calls[0][0];
  function Probe() {
    const { mode, colorScheme } = useColorScheme();
    return <span data-testid="mode">{`${mode} ${colorScheme}`}</span>;
  }
  render(<Root><Probe /></Root>);
  return () => screen.getByTestId('mode').textContent;
}

/** The stylesheet with the CSS custom properties of the MUI theme. */
function muiVariables(): string {
  return Array.from(document.head.querySelectorAll('style[data-emotion="mui-global"]'))
    .map(style => style.textContent)
    .join('\n');
}

/** The names and values of the attributes of `<html>`. */
function htmlAttributes(): string[] {
  return Array.from(document.documentElement.attributes).map(attr => `${attr.name}=${attr.value}`);
}

/** The parts the MUI module draws. */
const PART_NAMES = ['Button', 'MenuTrigger', 'DisclosureToggle', 'Checkbox', 'TextInput', 'FieldValue', 'Chip', 'Badge', 'Avatar', 'Divider', 'Skeleton', 'ProgressBar', 'Spinner', 'Listbox', 'CopyButton',
  'Card'];

/** The names the parts or components were replaced under, in the order of the calls. */
function replacedNames(replace: { mock: { calls: unknown[][] } }): unknown[] {
  return replace.mock.calls.map(call => call[0]);
}

/**
 * The time a test loading the module under test may take. {@link load} evaluates the module with the
 * adapters of all parts and components and Material UI below them afresh; on a machine busy with
 * other builds that alone can take longer than the default timeout of a test.
 */
const LOAD_TIMEOUT_MS = 30_000;

// The first import also transforms all these modules, which the later imports then reuse: done once
// here, with a time of its own, instead of in whichever test comes first.
beforeAll(async () => {
  await import('./install');
  await import('@mui/material/styles');
}, 2 * LOAD_TIMEOUT_MS);

beforeEach(() => {
  vi.clearAllMocks();
});

afterEach(() => {
  cleanup();
  document.getElementById(STYLE_ELEMENT_ID)?.remove();
  document.head.querySelectorAll('style[data-emotion]').forEach(style => style.remove());
  document.documentElement.removeAttribute(MODE_ATTRIBUTE);
  localStorage.clear();
});

describe('installMui', () => {
  it('replaces all parts and components by default', async () => {
    const { installMui, COMPONENT_NAMES, replace, replacePart } = await load();

    installMui({ theme: {} });

    expect(COMPONENT_NAMES).toHaveLength(33);
    expect(replacedNames(replacePart)).toEqual(PART_NAMES);
    expect(replacedNames(replace)).toEqual(COMPONENT_NAMES.filter(name => !PART_NAMES.includes(name)));
    expect(replacedNames(replace)).not.toContain('TLButton');
    // The option chips draw their toggles and their read-only values through the parts.
    expect(replacedNames(replace)).not.toContain('TLOptionChips');
    expect(replacedNames(replace)).not.toContain('TLCheckbox');
    expect(replacedNames(replace)).not.toContain('TLTextInput');
    expect(replacedNames(replace)).not.toContain('TLPasswordInput');
    expect(replacedNames(replace)).not.toContain('TLNumberInput');
    // The progress control draws its bar through the part.
    expect(replacedNames(replace)).not.toContain('TLProgress');
    // The avatar control draws its circle through the part.
    expect(replacedNames(replace)).not.toContain('TLAvatar');
    replacePart.mock.calls.forEach(([, adapter]) => expect(adapter).toBeTypeOf('function'));
    replace.mock.calls.forEach(([, adapter]) => expect(adapter).toBeTypeOf('function'));
  }, LOAD_TIMEOUT_MS);

  it('replaces all parts and components for the selection "all"', async () => {
    const { installMui, COMPONENT_NAMES, ALL_COMPONENTS, replace, replacePart } = await load();

    installMui({ theme: {}, replace: ALL_COMPONENTS });

    expect([...replacedNames(replacePart), ...replacedNames(replace)]).toEqual([...COMPONENT_NAMES]);
  }, LOAD_TIMEOUT_MS);

  it('replaces exactly the selected parts and components', async () => {
    const { installMui, replace, replacePart } = await load();

    installMui({ theme: {}, replace: ['MenuTrigger', 'TLText'] });

    expect(replacedNames(replacePart)).toEqual(['MenuTrigger']);
    expect(replacedNames(replace)).toEqual(['TLText']);
  });

  it('replaces a selected part as part, not as component', async () => {
    const { installMui, replace, replacePart } = await load();

    installMui({ theme: {}, replace: ['Button'] });

    expect(replacedNames(replacePart)).toEqual(['Button']);
    expect(replace).not.toHaveBeenCalled();
  });

  it('registers the root wrapper for an empty selection too', async () => {
    const { installMui, replace, replacePart, registerRootWrapper } = await load();

    installMui({ theme: {}, replace: [] });

    expect(replace).not.toHaveBeenCalled();
    expect(replacePart).not.toHaveBeenCalled();
    expect(registerRootWrapper).toHaveBeenCalledTimes(1);
  });

  it('provides the theme to the MUI components below the root wrapper', async () => {
    const { installMui, registerRootWrapper, useTheme } = await load();

    installMui({
      theme: {
        palette: { primary: { main: PRIMARY } },
        // Options computed from the theme are evaluated by createTheme.
        typography: palette => ({ h6: { color: palette.primary.main } }),
      },
    });

    expect(registerRootWrapper).toHaveBeenCalledTimes(1);
    const Root = registerRootWrapper.mock.calls[0][0];
    function Probe() {
      const theme = useTheme();
      return <span>{`${theme.palette.primary.main} ${String(theme.typography.h6.color)}`}</span>;
    }
    render(<Root><Probe /></Root>);

    expect(screen.getByText(`${PRIMARY} ${PRIMARY}`)).toBeTruthy();
  });

  it('puts the rules of Material UI into its cascade layer', async () => {
    const { installMui, registerRootWrapper } = await load();
    installMui({ theme: TWO_SCHEMES, replace: [] });
    const Root = registerRootWrapper.mock.calls[0][0];
    const { default: Button } = await import('@mui/material/Button');

    render(<Root><Button>Probe</Button></Root>);

    // Emotion writes an empty rule for the class of a component besides the block of its rules.
    const rules = Array.from(document.head.querySelectorAll('style[data-emotion]'))
      .map(style => style.textContent ?? '')
      .filter(text => !/^[^{]*\{\}$/.test(text.trim()));
    expect(rules.some(rule => rule.includes('MuiButton-root{font-family'))).toBe(true);
    expect(muiVariables()).toContain('--app-palette-primary-main');
    rules.forEach(rule => expect(rule.slice(0, 40)).toMatch(new RegExp(`^@layer ${CSS_LAYER}\\{`)));
  });

  it('writes the styles of Material UI after the layer order of the page', async () => {
    const layerOrder = document.createElement('style');
    layerOrder.textContent = '@layer tl, mui;';
    document.head.prepend(layerOrder);
    const { installMui, registerRootWrapper } = await load();
    installMui({ theme: TWO_SCHEMES, replace: [] });
    const Root = registerRootWrapper.mock.calls[0][0];
    const { default: Button } = await import('@mui/material/Button');

    render(<Root><Button>Probe</Button></Root>);

    const styles = Array.from(document.head.querySelectorAll('style'));
    expect(styles[0]).toBe(layerOrder);
    expect(document.head.querySelectorAll('style[data-emotion="mui-global"]').length).toBeGreaterThan(0);
    layerOrder.remove();
  });

  it('writes the styling properties derived from the theme into the page', async () => {
    const { installMui } = await load();

    installMui({ theme: { palette: { primary: { main: PRIMARY } } } });

    const style = document.getElementById(STYLE_ELEMENT_ID);
    expect(style?.textContent).toContain(`${DS.surfaceBrand}: ${PRIMARY};`);
  });

  it('fails on a second installation', async () => {
    const { installMui, replace, replacePart } = await load();
    installMui({ theme: {}, replace: ['Button', 'TLText'] });

    expect(() => installMui({ theme: {} })).toThrow(/already installed/);
    expect(replacePart).toHaveBeenCalledTimes(1);
    expect(replace).toHaveBeenCalledTimes(1);
  });

  it('fails for a component without adapter and installs nothing', async () => {
    const { installMui, replace, replacePart, registerRootWrapper } = await load();

    expect(() => installMui({ theme: {}, replace: ['Button', 'TLTable' as never] })).toThrow(/TLTable/);
    expect(replace).not.toHaveBeenCalled();
    expect(replacePart).not.toHaveBeenCalled();
    expect(registerRootWrapper).not.toHaveBeenCalled();
    expect(document.getElementById(STYLE_ELEMENT_ID)).toBeNull();
  });

  it('fails for the component of a button, which is drawn through its part', async () => {
    const { installMui, replace, replacePart } = await load();

    expect(() => installMui({ theme: {}, replace: ['TLButton' as never] })).toThrow(/TLButton.*Known components: Button, MenuTrigger/);
    expect(replace).not.toHaveBeenCalled();
    expect(replacePart).not.toHaveBeenCalled();
  });
});

describe('the color schemes of the MUI theme', () => {
  it('are in effect in the mode of the design system they are named after', async () => {
    await renderModeProbe(TWO_SCHEMES);

    const css = muiVariables();
    const dark = css.indexOf(`[${MODE_ATTRIBUTE}="dark"]{`);
    expect(css).toContain(`:root,[${MODE_ATTRIBUTE}="light"]{`);
    expect(dark).toBeGreaterThan(0);
    expect(css.substring(dark)).toContain(`--app-palette-primary-main:${DARK_PRIMARY};`);
  });

  it('leave <html> and the local storage to the UI theme', async () => {
    document.documentElement.setAttribute(MODE_ATTRIBUTE, 'dark');
    const before = htmlAttributes();

    await renderModeProbe(TWO_SCHEMES);
    document.documentElement.setAttribute(MODE_ATTRIBUTE, 'light');
    await act(async () => {});

    expect(htmlAttributes()).toEqual(before.map(attr => attr.replace('=dark', '=light')));
    expect(localStorage.length).toBe(0);
  });

  it('follow the mode of the design system in the color scheme context', async () => {
    document.documentElement.setAttribute(MODE_ATTRIBUTE, 'dark');
    const mode = await renderModeProbe(TWO_SCHEMES);
    expect(mode()).toBe('dark dark');

    await act(async () => document.documentElement.setAttribute(MODE_ATTRIBUTE, 'light'));
    expect(mode()).toBe('light light');

    await act(async () => document.documentElement.setAttribute(MODE_ATTRIBUTE, 'dark'));
    expect(mode()).toBe('dark dark');
  });

  it('of a theme with a single scheme is in effect in every mode', async () => {
    document.documentElement.setAttribute(MODE_ATTRIBUTE, 'dark');
    const mode = await renderModeProbe({ palette: { primary: { main: PRIMARY } } });

    const css = muiVariables();
    expect(css).toContain(`--mui-palette-primary-main:${PRIMARY};`);
    expect(css).not.toContain(`[${MODE_ATTRIBUTE}="dark"]`);
    expect(mode()).toBe('light light');
    expect(localStorage.length).toBe(0);
  });
});

describe('the mode of the page', () => {
  /** The client API of the page's theme script, with the function holding the page in a mode. */
  function themeScript() {
    const api = { lockMode: vi.fn() };
    (window as unknown as Record<string, unknown>).tlTheme = api;
    return api.lockMode;
  }

  afterEach(() => {
    delete (window as unknown as Record<string, unknown>).tlTheme;
  });

  it('is held in the scheme of a theme with a single light scheme', async () => {
    const lock = themeScript();
    const { installMui } = await load();

    installMui({ theme: { palette: { primary: { main: PRIMARY } } }, replace: [] });

    expect(lock.mock.calls).toEqual([['light']]);
  });

  it('is held in the scheme of a theme with a single dark scheme', async () => {
    const lock = themeScript();
    const { installMui } = await load();

    installMui({ theme: { palette: { mode: 'dark' } }, replace: [] });

    expect(lock.mock.calls).toEqual([['dark']]);
  });

  it('follows the selected UI theme for a theme with a light and a dark scheme', async () => {
    const lock = themeScript();
    const { installMui } = await load();

    installMui({ theme: TWO_SCHEMES, replace: [] });

    expect(lock).not.toHaveBeenCalled();
  });

  it('is left alone on a page without the theme script', async () => {
    const { installMui } = await load();

    expect(() => installMui({ theme: {}, replace: [] })).not.toThrow();
  });
});
