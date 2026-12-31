// The buttons the design system collapses while nobody uses them, drawn as MUI icon buttons.

/// <reference types="vite/client" />
import { describe, it, expect, afterEach } from 'vitest';
import { cleanup, render } from '@testing-library/react';
import IconButton from '@mui/material/IconButton';
import { createMuiRoot, createPageThemes } from '../MuiRoot';
import { COLLAPSED_BUTTONS } from './button-look';

/** The stylesheets of the components of the design system, by their path. */
const DESIGN_SYSTEM: Record<string, string> = import.meta.glob(
  '../../../tl-design-system/src/components/*/*.css', { query: '?raw', import: 'default', eager: true });

/** The properties that make up the room of a button. */
const ROOM = ['width', 'min-width', 'padding-inline', 'border-width', 'margin-inline-start', 'overflow'];

const COMMENT = /\/\*[\s\S]*?\*\//g;
const MEDIA_BLOCK = /@media ([^{]+?)\s*\{((?:[^{}]*\{[^{}]*\})*)\s*\}/g;
const RULE = /([^{}]+)\{([^{}]*)\}/g;
const NO_WIDTH = /(?:^|[;\s])width:\s*0;/;

/** The rules of the design system that take the width of an element. */
function collapsingRules(): Array<{ media: string; selector: string; body: string }> {
  return Object.values(DESIGN_SYSTEM).flatMap(css =>
    Array.from(css.replace(COMMENT, '').matchAll(MEDIA_BLOCK)).flatMap(([, media, block]) =>
      Array.from(block.matchAll(RULE))
        .filter(([, , body]) => NO_WIDTH.test(body))
        .map(([, selector, body]) => ({ media, selector: selector.trim(), body }))));
}

/** The rules of Material UI in the page, those in a media block with its condition. */
function muiRules(): Array<{ media: string; rule: CSSStyleRule }> {
  const collect = (rules: CSSRuleList, media: string): Array<{ media: string; rule: CSSStyleRule }> =>
    Array.from(rules).flatMap(rule =>
      rule instanceof CSSStyleRule ? [{ media, rule }]
        : collect((rule as CSSGroupingRule).cssRules ?? [], rule instanceof CSSMediaRule ? rule.media.mediaText : media));
  return Array.from(document.styleSheets).flatMap(sheet => collect(sheet.cssRules, ''));
}

/** A selector without the white space the style engine drops. */
const normalized = (selector: string) => selector.replace(/\s*([>,])\s*/g, '$1');

afterEach(() => {
  cleanup();
});

describe('a button the design system collapses', () => {
  it('is known for every rule of the design system that takes a width', () => {
    const rules = collapsingRules();

    expect(rules.map(({ media, selector }) => ({ media, selector }))).toEqual(COLLAPSED_BUTTONS);
    for (const { body } of rules) {
      expect(ROOM.filter(property => !body.includes(`${property}:`))).toEqual([]);
    }
  });

  it.each(['small', 'medium'] as const)('leaves its room to the design system as an MUI icon button (%s)', size => {
    const MuiRoot = createMuiRoot(createPageThemes({}));
    render(<MuiRoot><IconButton size={size} /></MuiRoot>);

    const rules = muiRules();
    for (const { media, selector } of COLLAPSED_BUTTONS) {
      const found = rules.filter(entry => entry.media === media
        && normalized(entry.rule.selectorText).endsWith(`:is(${normalized(selector)})`));
      expect(found.length, selector).toBeGreaterThan(0);
      const text = found[0].rule.cssText;
      expect(ROOM.filter(property => !text.includes(`${property}: revert-layer`))).toEqual([]);
    }
  });
});
