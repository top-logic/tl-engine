// Support of the wire tests of the adapters.
//
// A replacement registered with replace(...) receives the state the server sends for a TopLogic
// control and must answer with the commands the server understands. A wire test mounts an adapter
// as the bridge does -- inside a TLControlContext holding the control's state, below the
// root wrapper of this module -- and records the commands instead of sending them.

import React from 'react';
import { vi } from 'vitest';
import { act, render } from '@testing-library/react';
import {
  TLControlContext, KeyboardScopeProvider, FieldLabelContext, FormLayoutContext, ButtonDefaults, useKeyboardBinding,
  useTLState, register, DisplayClassProvider, resetTableViewPreferencesForTest, CMD_VALUE_CHANGED,
} from 'tl-react-bridge';
import type { TLCellProps, FieldLabel, FormLayout, OptionDescriptor, ButtonDefaultsValue, ChildControlJson, DisplayClass } from 'tl-react-bridge';
import type { ThemeOptions } from '@mui/material/styles';
import { createMuiRoot, createPageThemes } from '../MuiRoot';
import { clearI18NCache } from '../../../com.top_logic.layout.react/react-src/bridge/i18n';

/** The macrotask queue of Node, which the tests run in (no Node typings in this module). */
declare function setImmediate(callback: () => void): unknown;

/** The root wrapper the adapters are mounted below: the one of the MUI default theme. */
const MuiRoot = createMuiRoot(createPageThemes({}));

/** The ID of the control under test. */
export const CONTROL_ID = 'c1';

/** A request of the bridge for translated texts, with the requested keys. */
const I18N_REQUEST = /react-api\/i18n\?keys=([^&]*)/;

/** A command the adapter sent: its name and its arguments. */
export type SentCommand = [command: string, args: Record<string, unknown>];

type ControlContext = NonNullable<React.ContextType<typeof TLControlContext>>;

/**
 * The context the bridge mounts a control in. Its store offers what useTLState() and
 * useTLFieldValue() use: the state, and the local patch a field applies when its value changes
 * (so that a field shows the value it sent, as it does in the bridge).
 */
/** Applies a patch to the state of the control mounted last, see {@link patchState}. */
let applyServerPatch: (patch: Record<string, unknown>) => void = () => {};

/**
 * Sends a state patch to the control mounted last, as the server does after a command (e.g. the
 * options a field asked for).
 */
export function patchState(patch: Record<string, unknown>) {
  act(() => applyServerPatch(patch));
}

function contextOf(initial: Record<string, unknown>, controlId: string): ControlContext {
  let snapshot = initial;
  const listeners = new Set<() => void>();
  const store = {
    getSnapshot: () => snapshot,
    subscribeStore: (listener: () => void) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    applyPatch: (patch: Record<string, unknown>) => {
      snapshot = { ...snapshot, ...patch };
      listeners.forEach(listener => listener());
    },
  };
  applyServerPatch = store.applyPatch;
  return { controlId, windowName: 'w', store } as unknown as ControlContext;
}

/**
 * A binding of a gesture outside the adapter's keyboard scope (the page, a dialog around a
 * table): it receives the gesture whenever the adapter declines it.
 */
function OuterBinding({ gesture, onGesture }: { gesture: string; onGesture: () => void }) {
  useKeyboardBinding(gesture, () => {
    onGesture();
    return true;
  });
  return null;
}

/** Options of {@link mountAdapter}. */
export interface MountOptions {
  /** A gesture bound outside the adapter's scope, with the callback it triggers. */
  outer?: { gesture: string; onGesture: () => void };

  /** The label association of a form field around the adapter. */
  fieldLabel?: FieldLabel;

  /** The form layout around the adapter; absent: none. */
  formLayout?: FormLayout;

  /** The defaults a container around the adapter gives its buttons; absent: none. */
  buttonDefaults?: ButtonDefaultsValue;

  /** The display class of the app shell around the adapter; absent: none (regular). */
  displayClass?: DisplayClass;

  /** The options of the theme the adapter renders with; absent: the MUI default theme. */
  theme?: ThemeOptions;

  /**
   * The ID of the control; absent: {@link CONTROL_ID}. A test mounting a second control of the same page
   * (two tables sharing the view of the person) gives it an ID of its own; the commands of every control mounted
   * are recorded by the call that mounted it.
   */
  controlId?: string;

  /** Texts answering the given keys, fetched anew; absent: each key is answered with itself. */
  translations?: Record<string, string>;
}

/** The recorders of the commands of the controls mounted, by control ID: one fetch answers all of them. */
const recorders = new Map<string, (command: string, args: Record<string, unknown>) => void>();

/** The contexts of the controls mounted, by control ID. */
const contexts = new Map<string, ControlContext>();

/**
 * Publishes the value of a choice field after a command changing it, as the server does: it answers
 * the values of the chosen options with their descriptions.
 */
function publishChoice(controlId: string, command: string, args: Record<string, unknown>) {
  const store = contexts.get(controlId)?.store;
  const ids = args?.value;
  if (store === undefined || command !== CMD_VALUE_CHANGED || !Array.isArray(ids)) {
    return;
  }
  const state = store.getSnapshot() as { value?: OptionDescriptor[]; options?: OptionDescriptor[] };
  if (!Array.isArray(state.value)) {
    return;
  }
  const known = [...state.value, ...(state.options ?? [])];
  act(() => store.applyPatch({
    value: ids.map(id => known.find(option => option.value === id)).filter(option => option !== undefined),
  }));
}

/**
 * Mounts the adapter like the bridge does and returns the recorded commands.
 *
 * useTLCommand() posts through the bridge's command channel; the stub answers every request, and
 * the recorded request bodies are the commands the adapter sent.
 */
export function mountAdapter(
  Adapter: React.FC<TLCellProps>,
  state: Record<string, unknown>,
  options: MountOptions = {},
) {
  const controlId = options.controlId ?? CONTROL_ID;
  const sent = vi.fn<(...command: SentCommand) => void>();
  recorders.set(controlId, sent);
  if (options.translations !== undefined) {
    // The texts given replace those another test has fetched.
    clearI18NCache();
  }
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    const i18n = I18N_REQUEST.exec(url);
    if (i18n !== null) {
      // Each key is answered with itself, so a test finds a translated text by its key, unless the test
      // gives the text.
      const keys = decodeURIComponent(i18n[1]).split(',');
      const texts = Object.fromEntries(keys.map(key => [key, options.translations?.[key] ?? key]));
      return new Response(JSON.stringify(texts), { status: 200, headers: { 'Content-Type': 'application/json' } });
    }
    const body = JSON.parse(String(init?.body ?? '{}'));
    recorders.get(body.controlId)?.(body.command, body.arguments);
    publishChoice(body.controlId, body.command, body.arguments);
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const snapshot = { ...state };
  const context = contextOf(snapshot, controlId);
  contexts.set(controlId, context);
  const outer = options.outer;
  const control = (
    <FieldLabelContext.Provider value={options.fieldLabel ?? null}>
      <TLControlContext.Provider value={context}>
        <Adapter controlId={controlId} state={snapshot} />
      </TLControlContext.Provider>
    </FieldLabelContext.Provider>
  );
  const defaulted = options.buttonDefaults === undefined
    ? control
    : <ButtonDefaults {...options.buttonDefaults}>{control}</ButtonDefaults>;
  const adapter = options.displayClass === undefined
    ? defaulted
    : <DisplayClassProvider value={options.displayClass}>{defaulted}</DisplayClassProvider>;
  const Root = options.theme === undefined ? MuiRoot : createMuiRoot(createPageThemes(options.theme));
  render(
    <Root>
      {outer && <OuterBinding gesture={outer.gesture} onGesture={outer.onGesture} />}
      <KeyboardScopeProvider>
        {options.formLayout === undefined
          ? adapter
          : <FormLayoutContext.Provider value={options.formLayout}>{adapter}</FormLayoutContext.Provider>}
      </KeyboardScopeProvider>
    </Root>,
  );
  return sent;
}

/** The attributes by which the server hands the table view of the person to the page: values on the root element. */
const TABLE_VIEW_ATTRIBUTES = ['data-tl-table-view', 'data-tl-table-striped', 'data-tl-table-column-lines'];

/**
 * Sets the table view of the person on the root element of the page, where the server writes it and the user menu
 * changes it; the tables follow it from there. Not synchronous for a table already mounted: the store learns of it
 * from the observer of the element.
 */
export function setTableView(view: { striped?: boolean; columnLines?: boolean }) {
  const html = document.documentElement;
  html.setAttribute('data-tl-table-view', '');
  html.toggleAttribute('data-tl-table-striped', view.striped === true);
  html.toggleAttribute('data-tl-table-column-lines', view.columnLines === true);
}

/**
 * Forgets the table view of the person, which the tables of a page share through the store of the bridge: the store,
 * and the values on the root element it would read again. A test file mounting tables calls it in `beforeEach` and in
 * `afterEach`, so that the view one test chose does not reach the next.
 */
export function resetTableView() {
  for (const name of TABLE_VIEW_ATTRIBUTES) {
    document.documentElement.removeAttribute(name);
  }
  resetTableViewPreferencesForTest();
}

/**
 * Waits until the command channel has handed all queued commands to fetch.
 *
 * <p>Waits for macrotasks through `setImmediate`, which a test faking only `setTimeout` (to drive
 * a debounce) leaves real.</p>
 */
export async function settle() {
  for (let round = 0; round < 5; round++) {
    for (let i = 0; i < 10; i++) {
      await Promise.resolve();
    }
    await new Promise<void>(resolve => setImmediate(() => resolve()));
  }
}

/** Fakes the timers a field debounces its value with and the clock, leaving the timers {@link settle} waits for. */
export function fakeDebounceTimers() {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
}

/**
 * Lets the pointer devices of the page match `(pointer: fine)`, so that the MUI X pickers render
 * their desktop variant (jsdom implements no media queries).
 */
export function matchDesktopPointer() {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: true,
    media: query,
    onchange: null,
    addEventListener() {},
    removeEventListener() {},
    addListener() {},
    removeListener() {},
    dispatchEvent: () => false,
  }));
}

/** The component name of the stand-in for a control embedded in the state of the adapter. */
const TEST_CHILD = 'MuiWireTestChild';

/**
 * The stand-in for an embedded control: an element carrying its control ID and showing the text
 * of its state, with a text input when its state asks for one (a field a dialog focuses first).
 */
function TestChild({ controlId }: TLCellProps) {
  const state = useTLState() as { text?: string; field?: boolean };
  return (
    <div id={controlId}>
      {state.text}
      {state.field === true && <input aria-label={state.text} />}
    </div>
  );
}

register(TEST_CHILD, TestChild);

/**
 * A control embedded in the state of the adapter (a ChildControl), rendered by a stand-in that shows
 * the given text.
 *
 * @param controlId The ID of the embedded control, the ID of the element it renders.
 * @param text The text the stand-in shows.
 * @param field Whether the stand-in contains a text input labelled with the text.
 */
export function childControl(controlId: string, text: string, field = false): ChildControlJson {
  return { controlId, module: TEST_CHILD, state: { text, field } } as ChildControlJson;
}

/**
 * The style rules of the page in their order, including the rules inside a grouping rule: the rules
 * of Material UI are inside the block of its CSS cascade layer.
 */
export function styleRules(): CSSStyleRule[] {
  const result: CSSStyleRule[] = [];
  function collect(rules: CSSRuleList) {
    for (const rule of Array.from(rules)) {
      if (rule instanceof CSSStyleRule) {
        result.push(rule);
      } else if ('cssRules' in rule) {
        collect((rule as CSSGroupingRule).cssRules);
      }
    }
  }
  Array.from(document.styleSheets).forEach(sheet => collect(sheet.cssRules));
  return result;
}
