import React, { createContext, useContext, useSyncExternalStore, useCallback, useLayoutEffect, useRef, useEffect } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { flushSync } from 'react-dom';
import { getComponent } from './registry';
import { wrapRoot } from './root-wrapper';
import { installFileDrag } from './file-drag';
import { installTouchDrag } from './touch-drag';
import { connect, subscribe, unsubscribe } from './sse-client';
import { getApiBase, setMountContext } from './page-context';
import { createScope, registerScope, addBinding, pageScope, isCompositionKey, type BindingDescription, type GestureHandler, type KeyboardScope } from './keyboard-dispatcher';
import { useI18N } from './i18n';
import { pushTrap, firstFocusable, isBehindTrap } from './focus-trap';
import { focusIfLost } from './focus-after-remove';
import { FOCUS_STATE, useFocusRequest } from './focus-request';
import type { PendingFlush } from './command-channel';
import {
  BACKGROUND_COMMAND, CMD_COMMIT, CMD_SUBMIT, CMD_UPLOAD_REJECTED, CMD_VALUE_CHANGED, CMD_VALUE_TYPED,
  enqueueCommand, registerPendingFlush, unregisterPendingFlush,
} from './command-channel';
import { runCommandOnce } from './command-guard';
import type { CommandArguments, CommandOptions, CommandResponse } from './command-channel';
import { ARG_FILE_NAMES, ARG_REASON, sendUpload } from './upload-request';
import type { ChildControlJson } from '../state/control-state';

/**
 * Per-control state store compatible with React's useSyncExternalStore.
 */
class ControlStateStore {
  private _state: Record<string, unknown>;
  private _subscribers = new Set<() => void>();

  constructor(initialState: Record<string, unknown>) {
    this._state = { ...initialState };
  }

  getSnapshot = (): Record<string, unknown> => {
    return this._state;
  };

  subscribeStore = (callback: () => void): (() => void) => {
    this._subscribers.add(callback);
    return () => this._subscribers.delete(callback);
  };

  replaceState(newState: Record<string, unknown>): void {
    this._state = { ...newState };
    this._notify();
  }

  applyPatch(patch: Record<string, unknown>): void {
    this._state = { ...this._state, ...patch };
    this._notify();
  }

  private _notify(): void {
    for (const cb of this._subscribers) {
      cb();
    }
  }
}

interface TLControlContextValue {
  controlId: string;
  windowName: string;
  store: ControlStateStore;
}

const TLControlContext = createContext<TLControlContextValue | null>(null);

type StateListener = (state: Record<string, unknown>) => void;

/**
 * The client side of a control: its React root (for a top-level {@link mount}), its state store
 * and its SSE subscription.
 */
interface MountEntry {
  root: Root | null;
  store: ControlStateStore;
  sseListener: StateListener;

  /**
   * The live holders of the entry: one top-level {@link mount} or one or more
   * {@link createChildContext} callers.
   *
   * <p>It exists because a React re-render can create the next holder — reusing this entry and
   * its SSE subscription — before the previous holder's cleanup runs; tearing down on the first
   * {@link unmount} would then orphan the still-mounted component from further SSE patches. The
   * entry is torn down only when the last holder releases.</p>
   *
   * <p>An entry created for a child descriptor arriving with an SSE event (see
   * {@link registerChildDescriptors}) has no holder until a {@link TLChild} renders the child.</p>
   */
  refs: number;

  /**
   * The control describing this one, as long as the entry has no holder; {@code null} otherwise:
   * the control whose SSE update carried the descriptor this entry was created for, or, for a
   * descriptor nested in the state of another descriptor, the control of that other descriptor.
   */
  owner: string | null;

  /**
   * The entries created for descriptors in the SSE events of this control that have no holder
   * yet. They are torn down together with this entry.
   */
  owned: Set<string>;
}

/**
 * Map of mounted control IDs to their React roots, state stores, and SSE listeners.
 */
const _mounts = new Map<string, MountEntry>();

/**
 * The serialized state of the child descriptor last applied to a store, by store.
 *
 * <p>A descriptor is applied to a store once. Applying it again (when a parent remounts a child
 * with the descriptor it already held) would turn the child back to the state it had when the
 * parent serialized it, discarding the patches the child received since.</p>
 */
const _appliedDescriptors = new WeakMap<ControlStateStore, string>();

/**
 * Creates the entry of a control with a store holding the given state and subscribes it to the
 * SSE updates of the control.
 */
function createEntry(controlId: string, initialState: Record<string, unknown>, root: Root | null): MountEntry {
  const store = new ControlStateStore(initialState);
  // PatchEvents send partial state, StateEvents send full state; both arrive as a patch. Child
  // descriptors in the update are registered before the update reaches the store, so that their
  // own updates following in the same SSE batch find a listener.
  const sseListener = (data: Record<string, unknown>) => {
    registerChildDescriptors(controlId, data);
    store.applyPatch(data);
    releaseUndescribed(controlId);
  };
  subscribe(controlId, sseListener);
  return { root, store, sseListener, refs: 0, owner: null, owned: new Set() };
}

/**
 * Whether the given value is a child descriptor (see {@link ChildControlJson}).
 */
function isChildDescriptor(value: Record<string, unknown>): boolean {
  return typeof value.controlId === 'string'
    && typeof value.module === 'string'
    && typeof value.state === 'object' && value.state !== null && !Array.isArray(value.state);
}

/**
 * Makes sure every child control described in an update of the given control has its entry when
 * the update reaches the store.
 *
 * <p>The server creates a child control and sends the patches of the child in the same request as
 * the descriptor of the child in the state of its parent. A {@link TLChild} creates the entry of
 * the child only when React renders the parent's new state, which happens after the whole batch of
 * SSE events is dispatched. Without an entry, the patches of the child would find no listener and
 * the child would show the state of its descriptor.</p>
 *
 * <p>For each descriptor in the update (at any depth, also inside the state of another
 * descriptor), an entry missing so far is created from the descriptor's state, owned by the
 * control that describes it. A descriptor whose state has not been applied to an existing entry
 * is applied to its store. Either way, the descriptor counts as applied (see
 * {@link _appliedDescriptors}).</p>
 *
 * @param owner the control whose update contains the given value
 * @param value the update or a part of it
 */
function registerChildDescriptors(owner: string, value: unknown): void {
  if (Array.isArray(value)) {
    for (const element of value) {
      registerChildDescriptors(owner, element);
    }
    return;
  }
  if (value === null || typeof value !== 'object') {
    return;
  }
  const obj = value as Record<string, unknown>;
  if (isChildDescriptor(obj)) {
    registerChildDescriptor(owner, obj as unknown as ChildControlJson & { state: Record<string, unknown> });
    return;
  }
  for (const key in obj) {
    registerChildDescriptors(owner, obj[key]);
  }
}

/**
 * Registers a single child descriptor, see {@link registerChildDescriptors}.
 */
function registerChildDescriptor(
  owner: string,
  descriptor: ChildControlJson & { state: Record<string, unknown> }
): void {
  const childId = descriptor.controlId;
  const stateKey = JSON.stringify(descriptor.state);
  let entry = _mounts.get(childId);
  if (entry === undefined) {
    const ownerEntry = _mounts.get(owner);
    if (ownerEntry === undefined) {
      return;
    }
    entry = createEntry(childId, descriptor.state, null);
    entry.owner = owner;
    ownerEntry.owned.add(childId);
    _mounts.set(childId, entry);
    _appliedDescriptors.set(entry.store, stateKey);
    registerChildDescriptors(childId, descriptor.state);
  } else if (_appliedDescriptors.get(entry.store) !== stateKey) {
    _appliedDescriptors.set(entry.store, stateKey);
    registerChildDescriptors(childId, descriptor.state);
    entry.store.applyPatch(descriptor.state);
  }
}

/**
 * Tears down the entries the given control owns that have no holder and that its state no longer
 * describes: the server has dropped these children, so no holder will claim them again.
 */
function releaseUndescribed(controlId: string): void {
  const entry = _mounts.get(controlId);
  if (entry === undefined || entry.owned.size === 0) {
    return;
  }
  const described = new Set<string>();
  collectDescribed(entry.store.getSnapshot(), described);
  for (const childId of [...entry.owned]) {
    const child = _mounts.get(childId);
    if (child !== undefined && child.refs === 0 && child.owner === controlId && !described.has(childId)) {
      tearDown(childId, child);
    }
  }
}

/**
 * Collects the IDs of the child controls described in the given value, at any depth, also inside
 * the state of another descriptor.
 */
function collectDescribed(value: unknown, out: Set<string>): void {
  if (Array.isArray(value)) {
    for (const element of value) {
      collectDescribed(element, out);
    }
    return;
  }
  if (value === null || typeof value !== 'object') {
    return;
  }
  const obj = value as Record<string, unknown>;
  if (isChildDescriptor(obj)) {
    out.add(obj.controlId as string);
  }
  for (const key in obj) {
    collectDescribed(obj[key], out);
  }
}

/**
 * Removes the given entry with its SSE subscription and React root, together with the entries it
 * owns that still have no holder.
 */
function tearDown(controlId: string, entry: MountEntry): void {
  unsubscribe(controlId, entry.sseListener);
  if (entry.root) {
    entry.root.unmount();
  }
  if (_mounts.get(controlId) === entry) {
    _mounts.delete(controlId);
  }
  if (entry.owner !== null) {
    _mounts.get(entry.owner)?.owned.delete(controlId);
  }
  const owned = [...entry.owned];
  entry.owned.clear();
  for (const childId of owned) {
    const child = _mounts.get(childId);
    if (child !== undefined && child.refs === 0 && child.owner === controlId) {
      tearDown(childId, child);
    }
  }
}

/** Whether SSE has been connected. */
let _sseConnected = false;

/**
 * The attribute naming the control whose React root the element takes, see
 * {@code ReactControl.MOUNT_ATTRIBUTE}.
 *
 * <p>The mount point carries the control ID in this attribute, not as {@code id}: the ID belongs
 * to the root element the component renders (with {@code id={controlId}}), so that it is unique in
 * the document.</p>
 */
export const MOUNT_ATTRIBUTE = 'data-react-mount';

/** The CSS selector matching every mount point. */
const MOUNT_SELECTOR = '[' + MOUNT_ATTRIBUTE + ']';

/**
 * The mount point of the given control in the given root, see {@link MOUNT_ATTRIBUTE}; {@code null}
 * if there is none.
 */
export function findMountPoint(controlId: string, root: ParentNode = document): HTMLElement | null {
  for (const element of root.querySelectorAll<HTMLElement>(MOUNT_SELECTOR)) {
    if (element.getAttribute(MOUNT_ATTRIBUTE) === controlId) {
      return element;
    }
  }
  return null;
}

/** The controls whose mount points are the given element or lie within it. */
function mountedIn(element: Element): string[] {
  const result: string[] = [];
  const own = element.getAttribute(MOUNT_ATTRIBUTE);
  if (own) {
    result.push(own);
  }
  for (const inner of element.querySelectorAll<HTMLElement>(MOUNT_SELECTOR)) {
    result.push(inner.getAttribute(MOUNT_ATTRIBUTE)!);
  }
  return result;
}

/**
 * Mounts a React component into the mount point of the given control, see {@link findMountPoint}.
 */
export function mount(
  controlId: string,
  moduleName: string,
  initialState: Record<string, unknown>,
  windowName?: string,
  contextPath?: string
): void {
  const resolvedWindowName = windowName ?? '';
  setMountContext(contextPath, resolvedWindowName);

  // Connect SSE on first mount, or reconnect on page reload.
  // When contextPath is provided (from internalWrite()), a fresh page render is happening.
  // After an AJAX page reload, the JS module state persists (_sseConnected = true) but the
  // server-side AsyncContext for the old EventSource may have become invalid. Force a
  // reconnect to establish a fresh SSE connection.
  if (!_sseConnected) {
    _sseConnected = true;
    connect(getApiBase() + 'react-api/events?windowName=' + encodeURIComponent(resolvedWindowName));
  } else if (contextPath !== undefined) {
    connect(getApiBase() + 'react-api/events?windowName=' + encodeURIComponent(resolvedWindowName));
  }

  const element = findMountPoint(controlId);
  if (!element) {
    console.error('[TLReact] Mount point not found:', controlId);
    return;
  }

  const Component = getComponent(moduleName);
  if (!Component) {
    console.error('[TLReact] Component not registered:', moduleName);
    return;
  }

  // Clean up any existing mount for this controlId (e.g. after AJAX page reload).
  unmount(controlId);

  // Hide the mount point eagerly to prevent a visible flash when the control starts hidden.
  if (initialState.hidden === true) {
    element.style.display = 'none';
  }

  const root = createRoot(element);
  const entry = createEntry(controlId, initialState, root);
  entry.refs = 1;
  _mounts.set(controlId, entry);
  const store = entry.store;

  _lastWindowName = resolvedWindowName;

  const Wrapper = () => {
    const state = useSyncExternalStore(store.subscribeStore, store.getSnapshot);

    // Toggle visibility via display style when the server sends hidden state changes.
    // useLayoutEffect prevents any visible flash on state transitions.
    useLayoutEffect(() => {
      element.style.display = state.hidden === true ? 'none' : '';
    }, [state.hidden]);

    // A request of the server to focus the control, answered once the control is rendered.
    useFocusRequest(controlId, state[FOCUS_STATE], () => element);

    return React.createElement(
      TLControlContext.Provider,
      { value: { controlId, windowName: resolvedWindowName, store } },
      React.createElement(Component, { controlId, state })
    );
  };

  flushSync(() => {
    root.render(wrapRoot(React.createElement(Wrapper)));
  });
}

/**
 * Mounts a React form field component.
 */
export function mountField(
  controlId: string,
  moduleName: string,
  initialState: Record<string, unknown>
): void {
  mount(controlId, moduleName, initialState);
}

/**
 * Unmounts a React component by control ID, cleaning up its SSE subscription.
 *
 * <p>The last holder of a child control releasing it while the control describing it is still
 * mounted hands the child over to that control instead: the parent stops rendering the child for
 * a while - a list whose search hides the entry holding it - but the server keeps the child alive
 * and goes on sending its updates. The entry keeps receiving them, so a holder rendering the child
 * again shows its current state, not the one of the descriptor the parent still holds. The entry
 * goes with the parent, or as soon as the state of the parent no longer describes it.</p>
 *
 * @param controlId the control to release
 * @param parentId the control whose state describes the released child, if any
 */
export function unmount(controlId: string, parentId?: string): void {
  const entry = _mounts.get(controlId);
  if (!entry) {
    return;
  }
  // Reference-counted release: during a remount, the next holder can reuse this entry (see
  // createChildContext) before this cleanup runs. Only the last holder tears down, so the live
  // store keeps its SSE subscription across the remount instead of being orphaned.
  if (entry.refs > 1) {
    entry.refs--;
    return;
  }
  const parent = parentId === undefined || parentId === controlId ? undefined : _mounts.get(parentId);
  if (entry.root === null && parent !== undefined && describes(parent, controlId)) {
    entry.refs = 0;
    entry.owner = parentId!;
    parent.owned.add(controlId);
    return;
  }
  tearDown(controlId, entry);
}

/** Whether the state of the given entry describes the given child control. */
function describes(entry: MountEntry, childId: string): boolean {
  const described = new Set<string>();
  collectDescribed(entry.store.getSnapshot(), described);
  return described.has(childId);
}

/**
 * Returns true if the given id is currently mounted as a React control in this window.
 * Used by the TooltipHost to resolve a hovered DOM element to its owning control.
 */
export function isMountedControl(id: string): boolean {
  return _mounts.has(id);
}

/**
 * The current state of the given mounted control, {@code undefined} for a control that is not
 * mounted. Every update of the control replaces the state object, so an unchanged object means an
 * unchanged state.
 */
export function controlStateSnapshot(id: string): Record<string, unknown> | undefined {
  return _mounts.get(id)?.store.getSnapshot();
}

// --- Hooks ---

/**
 * The React context that provides control identity and state to TopLogic React components.
 *
 * Exported so that composite controls can wrap child components in a
 * {@code TLControlContext.Provider} pointing to a different (child) control.
 */
export { TLControlContext };
export type { TLControlContextValue };

/**
 * Creates a child control context value suitable for wrapping a sub-component in a
 * {@code TLControlContext.Provider}.
 *
 * <p>The child gets its own {@link ControlStateStore} and SSE subscription so that it can
 * independently receive state/patch events from the server.</p>
 *
 * @param childControlId the server-side control ID of the child control
 * @param initialState   the initial state sent by the server for the child
 * @returns a context value to be passed to {@code TLControlContext.Provider}
 */
export function createChildContext(
  childControlId: string,
  initialState: Record<string, unknown>
): TLControlContextValue {
  // Re-use an existing mount entry if the child was independently mounted or registered when its
  // descriptor arrived (see registerChildDescriptors).
  let entry = _mounts.get(childControlId);
  if (!entry) {
    entry = createEntry(childControlId, initialState, null);
    _mounts.set(childControlId, entry);
  } else if (entry.owner !== null) {
    // The first holder claims an entry registered for an arriving descriptor: from now on, its
    // holders decide its lifetime, not the control that described it.
    _mounts.get(entry.owner)?.owned.delete(childControlId);
    entry.owner = null;
  }
  // Register this holder. A matching unmount() releases it; the entry (and its SSE subscription)
  // survives until the last holder is gone, which keeps patches flowing across a remount.
  entry.refs++;

  // Inherit windowName from the parent context if available.
  const parentWindowName = _lastWindowName;

  return { controlId: childControlId, windowName: parentWindowName, store: entry.store };
}

/**
 * Applies the state of a child's descriptor to the store of the child, unless this descriptor
 * state is the one applied last (see {@link _appliedDescriptors}).
 *
 * @param context  the context of the child, see {@link createChildContext}
 * @param state    the state of the descriptor
 * @param stateKey the serialized form of {@code state}
 */
export function applyChildDescriptor(
  context: TLControlContextValue,
  state: Record<string, unknown>,
  stateKey: string
): void {
  if (_appliedDescriptors.get(context.store) === stateKey) {
    return;
  }
  _appliedDescriptors.set(context.store, stateKey);
  context.store.applyPatch(state);
}

/**
 * Records the state of a child's descriptor as applied to the store of the child, unless a
 * descriptor has been applied to it before: the store started with this state or has received
 * newer state since.
 *
 * @param context the context of the child, see {@link createChildContext}
 * @param state   the state of the descriptor
 */
export function adoptChildDescriptor(context: TLControlContextValue, state: Record<string, unknown>): void {
  if (!_appliedDescriptors.has(context.store)) {
    _appliedDescriptors.set(context.store, JSON.stringify(state));
  }
}

/** Tracks the last windowName used in mount() for child context inheritance. */
let _lastWindowName = '';

/**
 * Returns the current state of the enclosing TopLogic control.
 *
 * @typeParam T The type of the state: the state message of the component (e.g. `ButtonStateJson`
 *        for `TLButton`), see the types exported from 'tl-react-bridge'. The state is not checked
 *        at runtime; the type states what the server side of the control sends.
 */
export function useTLState<T extends object = Record<string, unknown>>(): T {
  const ctx = useContext(TLControlContext);
  if (!ctx) {
    throw new Error('useTLState must be used inside a TLReact-mounted component.');
  }
  return useSyncExternalStore(ctx.store.subscribeStore, ctx.store.getSnapshot) as T;
}

/**
 * Returns a function to send a command to the server for the enclosing control.
 *
 * <p>Commands are dispatched through the strict FIFO chain of {@link enqueueCommand}: they reach
 * the server in dispatch order, and an action command implicitly flushes all pending debounced
 * field values first (see {@link useTLFieldValue}), unless the given {@link CommandOptions} say
 * otherwise.</p>
 *
 * <p>The promise the returned function gives resolves once this command's answer has arrived, with
 * that answer: {@code success} and the fields the command's handler replied with (a msgbuf message
 * on the server, see {@code ReactCommandAnswer}), or {@code success: false} and the {@code error}
 * of a command that failed. It resolves with {@code undefined} when the command could not be
 * processed or was not sent, and never rejects.</p>
 *
 * <pre>
 * const sendCommand = useTLCommand();
 * const answer = await sendCommand('create', { name });
 * const id = answer?.[FIELD_ID] as string | undefined;
 * </pre>
 */
export function useTLCommand(): (
  command: string,
  args?: CommandArguments,
  options?: CommandOptions,
) => Promise<CommandResponse | undefined> {
  const ctx = useContext(TLControlContext);
  if (!ctx) {
    throw new Error('useTLCommand must be used inside a TLReact-mounted component.');
  }
  const controlId = ctx.controlId;
  const windowName = ctx.windowName;

  return useCallback(
    (command: string, args?: CommandArguments, options?: CommandOptions) => {
      return enqueueCommand(getApiBase() + 'react-api/command', {
        controlId,
        command,
        windowName,
        arguments: args ?? {},
      }, options);
    },
    [controlId, windowName]
  );
}

/** Options of a command sent through {@link useGuardedCommand}. */
export interface GuardedCommandOptions extends CommandOptions {
  /**
   * The ID of the command the control offers, `commandId` of the state of a button and of a menu
   * entry: the same at every place offering the command. Absent: the command is offered here only.
   */
  commandId?: string;
}

/**
 * Returns a function sending a command to the server for the enclosing control, like the one of
 * {@link useTLCommand}, that ignores every call while a command it sent before still awaits its
 * answer.
 *
 * <p>This is the guard against a double click: a button or a menu entry sends its command through
 * it, so a second press while the first one is processed - before the page is locked by the busy
 * overlay, or while its answer is on its way - does not execute the command a second time. An
 * ignored call resolves with {@code undefined} at once.</p>
 *
 * <p>A control offering a command that other controls offer as well passes its
 * {@link GuardedCommandOptions.commandId}: the places count as one, and a call is ignored while the
 * command runs from any of them.</p>
 */
export function useGuardedCommand(): (
  command: string,
  args?: Record<string, unknown>,
  options?: GuardedCommandOptions,
) => Promise<CommandResponse | undefined> {
  const sendCommand = useTLCommand();
  const pending = useRef(false);

  return useCallback(
    (command: string, args?: Record<string, unknown>, options?: GuardedCommandOptions) => {
      if (pending.current) {
        return Promise.resolve(undefined);
      }
      const { commandId, ...commandOptions } = options ?? {};
      return runCommandOnce(commandId, () => {
        pending.current = true;
        return sendCommand(command, args, commandOptions).finally(() => {
          pending.current = false;
        });
      });
    },
    [sendCommand]
  );
}

/**
 * State key under which an upload control publishes the maximum upload size in bytes. Must match
 * {@code UploadSupport#MAX_UPLOAD_SIZE}; a value of 0 means that there is no limit.
 */
const STATE_MAX_UPLOAD_SIZE = 'maxUploadSize';

/**
 * Reason of a {@link CMD_UPLOAD_REJECTED}: a folder was dropped, which is no file. Must match
 * {@code UploadRejection#FOLDER}.
 */
export const UPLOAD_REJECTED_FOLDER = 'folder';

/**
 * Returns a function telling the server that the client did not upload the files (or folders) of the
 * given names for the given reason, one of the {@code UPLOAD_REJECTED} constants. The server shows the
 * reason to the user.
 */
export function useUploadRejection(): (reason: string, fileNames: string[]) => Promise<CommandResponse | undefined> {
  const sendCommand = useTLCommand();
  return useCallback(
    (reason: string, fileNames: string[]) =>
      sendCommand(CMD_UPLOAD_REJECTED, { [ARG_REASON]: reason, [ARG_FILE_NAMES]: fileNames }),
    [sendCommand]
  );
}

/**
 * Returns a function to upload a FormData to the server for the enclosing control.
 *
 * <p>The control ID and window name are appended automatically. The server dispatches
 * to controls implementing the {@code UploadHandler} interface.</p>
 *
 * <p>A selection holding a file larger than the control's {@link STATE_MAX_UPLOAD_SIZE} limit is
 * not transmitted at all. The limit applies to each file on its own, not to the selection as a
 * whole. Instead of the upload, the {@link CMD_UPLOAD_REJECTED} command tells the server about the
 * refusal, which reports the limit to the user.</p>
 *
 * <p>The promise the returned function gives resolves with the answer of the upload: {@code success}
 * and the fields the control's {@code UploadHandler} replied with (a msgbuf message on the server,
 * see {@code ReactCommandAnswer}), e.g. the identifiers of the received files, or
 * {@code success: false} and the {@code error} of an upload that failed. It resolves with
 * {@code undefined} when the upload could not be processed or was not transmitted, and never
 * rejects.</p>
 */
export function useTLUpload(): (formData: FormData) => Promise<CommandResponse | undefined> {
  const ctx = useContext(TLControlContext);
  if (!ctx) {
    throw new Error('useTLUpload must be used inside a TLReact-mounted component.');
  }
  const controlId = ctx.controlId;
  const windowName = ctx.windowName;
  const store = ctx.store;
  const rejectUpload = useUploadRejection();

  return useCallback(
    (formData: FormData): Promise<CommandResponse | undefined> => sendUpload(formData, {
      controlId,
      windowName,
      limit: Number(store.getSnapshot()[STATE_MAX_UPLOAD_SIZE] ?? 0),
      reject: rejectUpload,
    }),
    [controlId, windowName, store, rejectUpload]
  );
}

/**
 * Returns a URL for fetching binary data from the enclosing control's DataProvider.
 */
export function useTLDataUrl(): string {
  const ctx = useContext(TLControlContext);
  if (!ctx) {
    throw new Error('useTLDataUrl must be used inside a TLReact-mounted component.');
  }
  return getApiBase() + 'react-api/data?controlId=' + encodeURIComponent(ctx.controlId)
    + '&windowName=' + encodeURIComponent(ctx.windowName);
}

/**
 * The span a field the user types in holds a typed value back before sending it, unless the server
 * names another one (`state.debounceMs`): long enough to coalesce a burst of keystrokes into one
 * round-trip, short enough that server-side validation can surface while the user pauses. The final
 * value is always sent on blur regardless.
 *
 * <p>One span for every typed input, so that a text, a number and a password field report at the
 * same pace.</p>
 */
export const VALUE_DEBOUNCE_MS = 300;

/**
 * Options for {@link useTLFieldValue}.
 */
export interface TLFieldValueOptions {
  /**
   * When > 0, the server `valueChanged` is debounced by this many milliseconds instead of being
   * sent on every {@link setValue}. The local store is still updated immediately on every call, so
   * the controlled input stays responsive; only the round-trip is coalesced. Use the returned
   * `flush` (e.g. on blur) to send any pending value immediately; a pending value is also flushed
   * automatically before any action command is dispatched (see {@link enqueueCommand}), so e.g.
   * submitting a dialog with Enter never races the debounce window. Leave 0/undefined for discrete
   * controls (checkbox, select) that should commit on every change.
   */
  debounceMs?: number;

  /**
   * When `true`, no typed value is sent while the user is still in the field: `setValue` only
   * updates the local store, and the pending value is sent by `flush` (on blur, on Enter), before
   * any action command (see {@link enqueueCommand}), or on unmount. Overrides
   * {@link TLFieldValueOptions.debounceMs}, except for {@link TLFieldValueOptions.sendWhileTyping}.
   *
   * For a field whose server-side model rewrites the text it is given - a value parsed and
   * re-formatted through a format, say - rather than storing it verbatim. Debouncing is not enough
   * there: it only decides *when* the round-trip happens, and whenever it happens mid-edit the
   * field is re-rendered from the normalized value, throwing away what was being typed. A comma
   * separated list is the clearest case: pausing after `"red, "` sends that text, which parses to
   * `["red"]` and formats back to `"red"` - the comma and the space the user just typed are gone
   * from under the cursor.
   */
  sendOnBlur?: boolean;

  /**
   * With {@link TLFieldValueOptions.sendOnBlur}, additionally reports what is typed so far with a
   * {@link CMD_VALUE_TYPED}, each time the typing pauses for {@link TLFieldValueOptions.debounceMs}.
   * The value stays pending all the same: it is shown as typed, whatever the server sends, and
   * `flush` sends it.
   */
  sendWhileTyping?: boolean;

  /** Called when the input is dropped by {@link revertPendingInput}, whether a value was pending or not. */
  onRevert?: () => void;
}

/** Whether the given values of a field are the same to the user: an empty text is no value. */
function sameInput(a: unknown, b: unknown): boolean {
  return (a ?? '') === (b ?? '');
}

/** How a mounted field drops its input, by the ID of its control. */
const _pendingInputReverts = new Map<string, () => void>();

/**
 * Drops the value the field of the given control holds back instead of sending it: the field shows
 * the value the server holds. Does nothing for a field holding back none.
 */
export function revertPendingInput(controlId: string): void {
  _pendingInputReverts.get(controlId)?.();
}

/**
 * Convenience hook for a form field value, returning `[value, setValue, flush, revert]`.
 *
 * <p>`setValue` always updates the local store immediately (optimistic, so a controlled input
 * reflects typing without a round-trip). With {@link TLFieldValueOptions.debounceMs} set, the
 * server `valueChanged` is debounced and `flush` sends any pending value at once (call it on
 * blur).</p>
 *
 * <p>`revert` drops a pending value instead of sending it: the local store gets back the value the
 * server holds - the one sent last, also while the value was pending - and `revert` returns it.
 * Without a pending value it returns the current value and changes nothing.
 * Where what was typed has been reported already ({@link TLFieldValueOptions.sendWhileTyping}), the
 * value shown again is sent, so that the server does not keep one the field no longer shows.</p>
 *
 * <p>A value the server sends while another one is pending - the answer to the edit before, for
 * instance - does not replace what the user is typing: the pending value stays shown, and is sent.
 * Only a held back value the user has changed back to the one the edit started with is dropped in
 * favor of the value sent by the server, unless an input typed in between was reported.</p>
 *
 * <p>A field that stops being editable takes no input any more: a pending value is dropped, and the
 * field shows the value of the server.</p>
 */
export function useTLFieldValue(
  options?: TLFieldValueOptions
): [unknown, (newValue: unknown) => void, () => Promise<void>, () => unknown] {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const ctx = useContext(TLControlContext);

  const sendOnBlur = options?.sendOnBlur === true;
  const sendWhileTyping = sendOnBlur && options?.sendWhileTyping === true;
  const debounceMs = options?.debounceMs ?? 0;
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const pendingRef = useRef<{ value: unknown } | null>(null);
  // The value of the store before the first change still pending.
  const editedRef = useRef<unknown>(undefined);
  // The value of the server while a change is pending, restored by revert: the edited one, until the
  // server sends another.
  const baseRef = useRef<unknown>(undefined);
  // Whether an input of the pending edit was reported while typing.
  const typedSentRef = useRef(false);

  // Identity-stable flush wrapper, registered on the command channel while a debounced value is
  // pending so that any action command flushes it before being sent (see enqueueCommand).
  const stableFlushRef = useRef<PendingFlush | null>(null);

  const send = useCallback(
    async (value: unknown): Promise<void> => {
      await sendCommand(CMD_VALUE_CHANGED, { value });
    },
    [sendCommand]
  );

  // Notes a value the server has sent since the last change, which the store holds in place of the
  // pending one.
  const followServer = useCallback((): void => {
    if (pendingRef.current !== null && ctx !== null) {
      const current = ctx.store.getSnapshot().value;
      if (current !== pendingRef.current.value) {
        baseRef.current = current;
      }
    }
  }, [ctx]);

  const flush = useCallback((): Promise<void> => {
    if (stableFlushRef.current !== null) {
      unregisterPendingFlush(stableFlushRef.current);
    }
    if (timerRef.current !== null) {
      clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    const pending = pendingRef.current;
    if (pending !== null) {
      followServer();
      pendingRef.current = null;
      const typedSent = typedSentRef.current;
      typedSentRef.current = false;
      if (sendOnBlur && !typedSent && sameInput(pending.value, editedRef.current)
          && !sameInput(baseRef.current, editedRef.current)) {
        // The user has changed nothing in the end, the server has: its value must not be overwritten.
        ctx?.store.applyPatch({ value: baseRef.current });
        return Promise.resolve();
      }
      if (ctx !== null && ctx.store.getSnapshot().value !== pending.value) {
        // The server has sent another value meanwhile: the one sent now stays shown.
        ctx.store.applyPatch({ value: pending.value });
      }
      return send(pending.value);
    }
    return Promise.resolve();
  }, [send, ctx, sendOnBlur, followServer]);

  // Reports the pending value after a typing pause and keeps it pending.
  const sendTyped = useCallback(async (): Promise<void> => {
    const pending = pendingRef.current;
    if (pending === null || (!typedSentRef.current && sameInput(pending.value, editedRef.current))) {
      // Nothing the server does not know: the value of the server must not be overwritten.
      return;
    }
    typedSentRef.current = true;
    await sendCommand(CMD_VALUE_TYPED, { value: pending.value }, BACKGROUND_COMMAND);
  }, [sendCommand]);

  // Sends the pending value before a command. A background command does not finish the edit of a
  // field reporting while typing: only what waits for the typing pause is reported at once.
  const flushFor = useCallback((background: boolean): Promise<void> => {
    if (!background || !sendWhileTyping) {
      return flush();
    }
    if (timerRef.current === null) {
      return Promise.resolve();
    }
    clearTimeout(timerRef.current);
    timerRef.current = null;
    return sendTyped();
  }, [flush, sendWhileTyping, sendTyped]);

  const flushRef = useRef(flush);
  flushRef.current = flush;
  const flushForRef = useRef(flushFor);
  flushForRef.current = flushFor;
  if (stableFlushRef.current === null) {
    stableFlushRef.current = (background) => flushForRef.current(background);
  }

  const setValue = useCallback(
    (newValue: unknown) => {
      if (pendingRef.current !== null) {
        followServer();
      } else if (sendOnBlur || debounceMs > 0) {
        editedRef.current = ctx?.store.getSnapshot().value;
        baseRef.current = editedRef.current;
      }
      // Optimistically update the local store so the controlled input reflects the new value
      // immediately, without waiting for a server round-trip.
      ctx?.store.applyPatch({ value: newValue });
      if (sendOnBlur) {
        // Hold the value back - no timer flushes it. flush() still sends it on blur, before any
        // action command, and on unmount, so nothing typed is ever lost.
        pendingRef.current = { value: newValue };
        registerPendingFlush(stableFlushRef.current!);
        if (timerRef.current !== null) {
          clearTimeout(timerRef.current);
          timerRef.current = null;
        }
        if (sendWhileTyping) {
          timerRef.current = setTimeout(() => {
            timerRef.current = null;
            void sendTyped();
          }, debounceMs);
        }
      } else if (debounceMs > 0) {
        pendingRef.current = { value: newValue };
        registerPendingFlush(stableFlushRef.current!);
        if (timerRef.current !== null) {
          clearTimeout(timerRef.current);
        }
        timerRef.current = setTimeout(() => {
          timerRef.current = null;
          void flushRef.current();
        }, debounceMs);
      } else {
        send(newValue);
      }
    },
    [send, ctx, debounceMs, sendOnBlur, sendWhileTyping, sendTyped, followServer]
  );

  const onRevertRef = useRef(options?.onRevert);
  onRevertRef.current = options?.onRevert;

  // Forgets the pending value. Answers whether an input of the edit was reported while typing.
  const dropPending = useCallback((): boolean => {
    if (stableFlushRef.current !== null) {
      unregisterPendingFlush(stableFlushRef.current);
    }
    if (timerRef.current !== null) {
      clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    pendingRef.current = null;
    const typedSent = typedSentRef.current;
    typedSentRef.current = false;
    return typedSent;
  }, []);

  const revert = useCallback((): unknown => {
    if (pendingRef.current === null) {
      return ctx?.store.getSnapshot().value;
    }
    followServer();
    const typedSent = dropPending();
    ctx?.store.applyPatch({ value: baseRef.current });
    if (typedSent) {
      // The server holds what was typed: it gets back the value the field shows again.
      void send(baseRef.current);
    }
    return baseRef.current;
  }, [ctx, dropPending, followServer, send]);

  // The server takes no input for a field that is not edited any longer, and sends its value together
  // with this change.
  const editable = state.editable !== false;
  useEffect(() => {
    if (!editable && pendingRef.current !== null) {
      dropPending();
      onRevertRef.current?.();
    }
  }, [editable, dropPending]);

  const fieldId = ctx?.controlId;
  useEffect(() => {
    if (fieldId === undefined) {
      return undefined;
    }
    const drop = (): void => {
      revert();
      onRevertRef.current?.();
    };
    _pendingInputReverts.set(fieldId, drop);
    return () => {
      if (_pendingInputReverts.get(fieldId) === drop) {
        _pendingInputReverts.delete(fieldId);
      }
    };
  }, [fieldId, revert]);

  // Flush a pending value if the field is unmounted mid-edit (e.g. a dialog closes before blur).
  useEffect(() => () => { void flushRef.current(); }, []);

  // A field that is not edited any longer shows the value of the server.
  const pending = editable ? pendingRef.current : null;
  return [pending !== null ? pending.value : state.value, setValue, flush, revert];
}

/**
 * Options for {@link useTLTypingField}.
 */
export interface TLTypingFieldOptions {
  /** The value an empty text is sent as: `''` for a text (the default), `null` for a number. */
  emptyValue?: '' | null;

  /**
   * Rewrites a text into the form it is stored in - a web address completed with its scheme, say.
   * Applied when the field is left and when an edit is finished with Enter, never while the user
   * is still typing, where it would fight the cursor.
   */
  normalize?: (text: string) => string;

  /**
   * Called when the input is dropped by {@link revertPendingInput}, e.g. by Escape on a rejected
   * one. For a field that keeps text of its own beyond the value and must drop it as well.
   */
  onRevert?: () => void;
}

/**
 * The value and handlers a typed field puts on its input, see {@link useTLTypingField}.
 */
export interface TLTypingField {
  /** The text the field shows, `''` for no value. */
  text: string;

  /** Sets the text typed: shown at once, sent as the state's typing behaviour says, and marks an edit. */
  setText: (text: string) => void;

  /** Sends a value held back at once, see {@link useTLFieldValue}. */
  flush: () => Promise<void>;

  /**
   * Finishes the edit: sends a value held back, then - with `state.commitEdits` and only after a
   * change - the {@link CMD_COMMIT} command. For a gesture that is a whole edit by itself, such as
   * the button emptying the input.
   */
  commit: () => Promise<void>;

  /**
   * Drops a value held back instead of sending it and ends the edit without a commit: the field
   * shows the value the server holds again. Returns that text, `''` for no value - for an input
   * that keeps text of its own beyond the value (the segments of a date input) and must be
   * reset to it.
   */
  revert: () => string;

  /** The blur handler of the input: normalizes the text and {@link TLTypingField.commit commits}. */
  onBlur: () => Promise<void>;

  /**
   * The key handler of a single-line input, `undefined` while the state asks for nothing on Enter.
   * Never attach it to a text area, where Enter is part of the text.
   */
  onKeyDown?: (e: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => void;
}

/**
 * The typing behaviour of a field with a `TypingFieldState`, shared by every typed input.
 *
 * <p>The text typed is shown at once. It is sent as {@link CMD_VALUE_CHANGED} after
 * `state.debounceMs` (default {@link VALUE_DEBOUNCE_MS}), or - with `state.sendValueOnBlur` - only
 * when the edit is finished: when the field is left, or with plain Enter in a single-line input.
 * Leaving the field always sends a value still held back. With `state.sendWhileTyping`, such a field
 * reports what is typed so far as {@link CMD_VALUE_TYPED} after each pause of `state.debounceMs`,
 * which is neither a commit nor a submit.</p>
 *
 * <p>With `state.commitEdits` each finished edit sends {@link CMD_COMMIT} once: leaving the field
 * after a change, or plain Enter in a single-line input after a change. A field left right after
 * such an Enter, without typing in between, sends no second commit; Enter or leaving the field
 * without a change sends none.</p>
 *
 * <p>{@link TLTypingField.revert} drops a value held back, for a field whose input is left
 * holding something that is no value.</p>
 *
 * <p>With `state.submitOnEnter` plain Enter in a single-line input sends {@link CMD_SUBMIT} with
 * the text as typed, after the commit; only then is the key's default action prevented, so that
 * Enter otherwise still reaches what binds it around the field (a dialog's default button).</p>
 *
 * <p>The Enter that ends the composition of an input method (for example for Japanese) is no plain
 * Enter: it sends neither the commit nor the submit (see {@link isCompositionKey}). The next Enter
 * does.</p>
 *
 * <p>All commands go through the FIFO chain of {@link enqueueCommand}, so the value reaches the
 * server before the commit, and the commit before the submit.</p>
 */
export function useTLTypingField(options?: TLTypingFieldOptions): TLTypingField {
  const state = useTLState<{
    debounceMs?: number;
    sendValueOnBlur?: boolean;
    sendWhileTyping?: boolean;
    commitEdits?: boolean;
    submitOnEnter?: boolean;
  }>();
  const sendCommand = useTLCommand();
  const dirtyRef = useRef(false);
  const sendOnBlur = state.sendValueOnBlur === true;
  const onRevert = options?.onRevert;
  const [value, setValue, flush, revertValue] = useTLFieldValue({
    debounceMs: state.debounceMs ?? VALUE_DEBOUNCE_MS,
    sendOnBlur,
    sendWhileTyping: state.sendWhileTyping === true,
    onRevert: () => {
      dirtyRef.current = false;
      onRevert?.();
    },
  });
  // Not `??`: a `null` given is the value asked for.
  const emptyValue = options?.emptyValue === null ? null : '';
  const normalize = options?.normalize;
  const commitEdits = state.commitEdits === true;
  const submitOnEnter = state.submitOnEnter === true;

  const text = value == null ? '' : String(value);

  const toValue = useCallback((t: string) => (t === '' ? emptyValue : t), [emptyValue]);

  const setText = useCallback((t: string) => {
    dirtyRef.current = true;
    setValue(toValue(t));
  }, [setValue, toValue]);

  // Sends the commit of a finished edit after a value still held back, once per edit.
  const commitEdit = useCallback((): Promise<void> => {
    const flushed = flush();
    if (!commitEdits || !dirtyRef.current) {
      return flushed;
    }
    dirtyRef.current = false;
    return sendCommand(CMD_COMMIT).then(() => undefined);
  }, [flush, commitEdits, sendCommand]);

  const revert = useCallback((): string => {
    dirtyRef.current = false;
    const restored = revertValue();
    return restored == null ? '' : String(restored);
  }, [revertValue]);

  const onBlur = useCallback(async () => {
    if (normalize !== undefined) {
      const normalized = normalize(text);
      if (normalized !== text) {
        setValue(toValue(normalized));
      }
    }
    await commitEdit();
  }, [normalize, text, setValue, toValue, commitEdit]);

  const handleKeyDown = useCallback(
    (e: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => {
      // The Enter that ends a composition is the input method's: the edit is not finished yet.
      if (e.key !== 'Enter' || e.shiftKey || e.altKey || e.ctrlKey || e.metaKey || isCompositionKey(e.nativeEvent)) {
        return;
      }
      const input = e.currentTarget;
      if (normalize !== undefined) {
        const normalized = normalize(input.value);
        if (normalized !== input.value) {
          input.value = normalized;
          setValue(toValue(normalized));
        }
      }
      // Read the value before dispatching: the event is no longer available afterwards.
      const typed = input.value;
      void commitEdit();
      if (submitOnEnter) {
        e.preventDefault();
        void sendCommand(CMD_SUBMIT, { value: typed });
      }
    },
    [normalize, setValue, toValue, commitEdit, submitOnEnter, sendCommand]
  );

  return {
    text,
    setText,
    flush,
    commit: commitEdit,
    revert,
    onBlur,
    onKeyDown: commitEdits || submitOnEnter || sendOnBlur ? handleKeyDown : undefined,
  };
}

// --- Keyboard scopes & gesture bindings ---

/**
 * The nearest enclosing keyboard scope. Provided by {@link KeyboardScopeProvider}
 * (a dialog, window or table) and consumed by {@link useKeyboardBinding}. Outside any
 * such surface the context is empty and bindings go to the dispatcher's page scope.
 */
const KeyboardScopeContext = createContext<KeyboardScope | null>(null);

/**
 * Provides a keyboard scope to its descendants and registers it on the global
 * keyboard dispatcher stack while mounted.
 *
 * <p>Gesture bindings contributed by descendant controls (via
 * {@link useKeyboardBinding}) land in this scope. The dispatcher walks scopes from
 * the innermost (deepest in the tree / most recently opened) outward, so a dialog's
 * scope sits above the page, and a table's scope nested in a dialog sits above the
 * dialog.</p>
 *
 * @param active
 *        Optional predicate; when it returns {@code false} the dispatcher skips this
 *        scope. Use it for focus-gated scopes (e.g. a table that only handles arrow
 *        keys while focused). Defaults to always active (modal dialogs/windows).
 * @param modal
 *        When true, the scope traps all gestures: keys it does not bind do not fall through to
 *        scopes below (the page behind a dialog). May change while the scope is open. Defaults to false.
 * @param label
 *        The name of the area of the scope (the title of a window, "Table"), which heads its keys in
 *        the overview of the keyboard shortcuts; absent: none.
 */
const KeyboardScopeProvider: React.FC<{ active?: () => boolean; modal?: boolean; label?: string; children?: React.ReactNode }> =
  ({ active, modal, label, children }) => {
    // Keep the latest predicate, modality and label without recreating the scope on every render.
    const activeRef = React.useRef(active);
    activeRef.current = active;
    const modalRef = React.useRef(modal);
    modalRef.current = modal;
    const labelRef = React.useRef(label);
    labelRef.current = label;
    const scope = React.useMemo(
      () => createScope(() => (activeRef.current ? activeRef.current() : true), () => modalRef.current === true,
        () => labelRef.current),
      []
    );
    React.useEffect(() => registerScope(scope), [scope]);
    return React.createElement(KeyboardScopeContext.Provider, { value: scope }, children);
  };

/**
 * Registers a gesture-&gt;handler binding into the nearest enclosing keyboard scope, or
 * into the dispatcher's page scope for a control that no {@link KeyboardScopeProvider}
 * encloses (a page toolbar's button, a form on a page).
 *
 * <p>The handler runs when the gesture is pressed and this scope is the innermost
 * active scope binding it. When several bindings in one scope share a gesture, the most
 * recently mounted is asked first (so a dialog's explicit Cancel action overrides the
 * window's built-in Escape). Returning {@code false} from the handler declines, letting
 * the dispatcher ask the binding mounted before it in the same scope, and after all of
 * them the outer scopes (e.g. a disabled button declining Enter).</p>
 *
 * @param gesture
 *        A gesture spec ("ENTER", "ESCAPE", "Ctrl+S", "Shift+ArrowDown") or array
 *        thereof; {@code null}/empty disables the binding.
 * @param handler
 *        Invoked on the gesture. Need not be stable; the latest closure is always used.
 * @param describe
 *        The name of what the binding does, listed in the overview of the keyboard shortcuts; it
 *        answers nothing while the binding is not in force (see {@link BindingDescription}). Need not
 *        be stable; the latest closure is always used. Absent: the binding is not listed.
 */
function useKeyboardBinding(gesture: string | string[] | null | undefined, handler: GestureHandler,
    describe?: BindingDescription): void {
  const scope = useContext(KeyboardScopeContext) ?? pageScope();
  const handlerRef = React.useRef(handler);
  handlerRef.current = handler;
  const describeRef = React.useRef(describe);
  describeRef.current = describe;
  const described = describe !== undefined;
  const gestures = gesture == null ? [] : (Array.isArray(gesture) ? gesture : [gesture]);
  const key = gestures.join('|');
  React.useEffect(() => {
    if (gestures.length === 0) {
      return;
    }
    const stable: GestureHandler = () => handlerRef.current();
    const stableDescribe: BindingDescription | undefined = described ? () => describeRef.current?.() : undefined;
    const removers = gestures.map(g => addBinding(scope, g, stable, stableDescribe));
    return () => removers.forEach(r => r());
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scope, key, described]);
}

/**
 * Registers a self-contained keyboard scope (no enclosing {@link KeyboardScopeProvider} needed)
 * while {@code active} is true, binding the given gesture-&gt;handler map.
 *
 * <p>Convenience for overlays (drawers, popups, context menus) that previously installed their own
 * {@code document.addEventListener('keydown', ...)} Escape handler. Registering on open gives the
 * scope a high stack position, so the innermost open overlay wins. Handlers are read live, so the
 * map's closures may change between renders.</p>
 */
function useStandaloneKeyboardScope(active: boolean, bindings: Record<string, GestureHandler>): void {
  const bindingsRef = React.useRef(bindings);
  bindingsRef.current = bindings;
  React.useEffect(() => {
    if (!active) {
      return;
    }
    const scope = createScope(() => true);
    for (const gesture of Object.keys(bindingsRef.current)) {
      addBinding(scope, gesture, () => bindingsRef.current[gesture]?.());
    }
    return registerScope(scope);
  }, [active]);
}

/** The name of Escape closing a dialog or window, in the overview of the keyboard shortcuts. */
const KEY_DIALOG_CLOSE = 'js.dialog.close';

/** The translations {@link EscapeToClose} uses. */
const ESCAPE_TO_CLOSE_I18N = { [KEY_DIALOG_CLOSE]: 'Close' };

/**
 * Binds Escape to {@code onClose} in the enclosing keyboard scope.
 *
 * <p>A component, not a hook: a dialog or window opens its own scope with a
 * {@link KeyboardScopeProvider} and renders this as the provider's first child, so the binding lands
 * in that scope - a hook called by the same component would bind into the scope around it. Being the
 * first child, it is overridden by an explicit action bound to Escape that mounts later.</p>
 *
 * <p>The overview of the keyboard shortcuts lists the key as "Close".</p>
 */
const EscapeToClose: React.FC<{ onClose: () => void }> = ({ onClose }) => {
  const i18n = useI18N(ESCAPE_TO_CLOSE_I18N);
  useKeyboardBinding('ESCAPE', () => {
    onClose();
    return true;
  }, () => i18n[KEY_DIALOG_CLOSE]);
  return null;
};

/**
 * Confines keyboard focus to {@code ref}'s element while {@code active}, moving focus into it on
 * activation and restoring focus to the previously focused element on deactivation.
 *
 * <p>Use on modal surfaces (dialogs/windows, popup menus) so the default focus is inside the
 * surface (its primary action can be triggered with Enter) rather than left in the background, and
 * so focus returns to its origin (e.g. a table) once the surface closes.</p>
 *
 * @param active
 *        Whether the trap is engaged (typically the surface's open state).
 * @param ref
 *        The container element to confine focus within.
 * @param mode
 *        Where to place initial focus: {@code 'field'} = the first form field (form dialogs),
 *        {@code 'first'} = the first focusable element (item menus), {@code 'container'} = the
 *        container itself (default; e.g. a menu that manages its own roving focus), or a function
 *        that picks the target in the container for a surface with an order of its own (a dialog).
 *        In every mode the fallback is the container - never an incidental title-bar button.
 * @param options
 *        {@code trap: false} moves focus in and gives it back, but does not confine it - a surface that
 *        is not modal (a drawer without scrim). {@code preventScroll: true} moves focus in without
 *        scrolling, for a surface that slides in from outside the clipped box of its area.
 *        {@code restore: 'from-inside'} gives the focus back only when it is still inside the
 *        surface or was dropped with it, not when the user has put it elsewhere meanwhile - a surface
 *        that is not modal and closes on a press outside, which may be a press into another field.
 *        {@code restoreTo} picks the element that gets the focus on deactivation instead of the
 *        previously focused one; it is called when the surface closes, so it can depend on how it was
 *        closed (a menu closed with Escape answers its trigger), and answering {@code null} keeps the
 *        previously focused element; one drawn anew meanwhile is found by its ID. {@code fallback} picks the element that gets a lost focus when
 *        the previously focused one has left the page, or nothing had the focus.
 *        {@code beneath: true} puts the trap under those already engaged, for a surface that becomes modal while it is
 *        open: a dialog opened over it stays the one the focus is confined to.
 *        <p>While another modal surface covers the element the focus returns to - the question a
 *        command asked before it closed this surface - the return waits until that one is closed.</p>
 *        <p>The focus returns without scrolling: closing the surface shows the page as the user left it.</p>
 */
function useFocusTrap(
  active: boolean,
  ref: { current: HTMLElement | null },
  mode: 'field' | 'first' | 'container' | ((container: HTMLElement) => HTMLElement | null) = 'container',
  options: {
    trap?: boolean;
    preventScroll?: boolean;
    restore?: 'always' | 'from-inside';
    restoreTo?: () => HTMLElement | null;
    fallback?: () => HTMLElement | null;
    beneath?: boolean;
  } = {}
): void {
  // Read when the surface closes, so it is the one of the latest render.
  const restoreToRef = React.useRef(options.restoreTo);
  restoreToRef.current = options.restoreTo;
  const fallbackRef = React.useRef(options.fallback);
  fallbackRef.current = options.fallback;
  React.useEffect(() => {
    if (!active) {
      return;
    }
    const el = ref.current;
    if (!el) {
      return;
    }
    const previous = document.activeElement as HTMLElement | null;

    // Preferred focus target, shared by the initial move-in and the escape pull-back so focus
    // never lands on an incidental control (e.g. the title-bar close button).
    const preferredTarget = (): HTMLElement | null => {
      const cur = ref.current;
      if (!cur) {
        return null;
      }
      const pick = typeof mode === 'function' ? mode(cur)
        : mode === 'field' ? firstFocusable(cur, true)
        : mode === 'first' ? firstFocusable(cur, false)
        : null;
      if (pick) {
        return pick;
      }
      if (!cur.hasAttribute('tabindex')) {
        cur.setAttribute('tabindex', '-1');
      }
      return cur;
    };
    const unpush = options.trap === false ? () => {} : pushTrap(() => ref.current, preferredTarget, options.beneath);

    const target = preferredTarget();
    if (target && target !== document.activeElement && !isBehindTrap(target)) {
      target.focus({ preventScroll: options.preventScroll === true });
    }

    return () => {
      unpush();
      if (options.restore === 'from-inside') {
        // The surface may already be gone, its focus then fell to the document body.
        const current = document.activeElement;
        const inside = current == null || current === document.body || el.contains(current);
        if (!inside) {
          return;
        }
      }
      const redirect = restoreToRef.current?.();
      const target = redirect && redirect.isConnected ? redirect : previous;
      const available = () => {
        // A control the page has drawn anew meanwhile - a list exchanged for another presentation - keeps its ID.
        const current = target && !target.isConnected && target.id ? document.getElementById(target.id) : target;
        return current && current.isConnected && current !== document.body
          && typeof current.focus === 'function' ? current : null;
      };
      const now = available();
      if (now && !isBehindTrap(now)) {
        now.focus({ preventScroll: true });
      } else {
        focusIfLost(() => available() ?? fallbackRef.current?.() ?? null);
      }
    };
  }, [active]);
}

export {
  KeyboardScopeContext,
  KeyboardScopeProvider,
  useKeyboardBinding,
  useStandaloneKeyboardScope,
  useFocusTrap,
  EscapeToClose,
};

// --- MutationObserver for auto-mount and auto-unmount ---

/**
 * Discovers unmounted mount points (see {@link MOUNT_ATTRIBUTE}) in the given root
 * and mounts them. Context ({@code windowName}, {@code contextPath}) is read
 * from per-element data attributes written by {@code ReactControl.write()}.
 *
 * <p>Safe to call at any time and multiple times — already-mounted elements
 * (present in {@code _mounts}) are skipped.</p>
 */
export function discoverAndMount(root: ParentNode = document.body): void {
  // Use the body's window name as the authoritative source. Pre-built control trees
  // from programmatically opened windows may carry the opener's window name on their
  // elements, but the body always reflects the current document's window identity.
  const bodyWindowName = document.body.dataset.windowName;
  const bodyContextPath = document.body.dataset.contextPath;

  const elements = root.querySelectorAll<HTMLElement>(MOUNT_SELECTOR);
  for (const el of elements) {
    const controlId = el.getAttribute(MOUNT_ATTRIBUTE);
    if (!controlId || _mounts.has(controlId)) {
      continue;
    }
    const moduleName = el.dataset.reactModule;
    const windowName = bodyWindowName ?? el.dataset.windowName;
    const contextPath = bodyContextPath ?? el.dataset.contextPath;
    if (!moduleName || windowName === undefined || contextPath === undefined) {
      continue;
    }
    const stateJson = el.dataset.reactState;
    const state = stateJson ? JSON.parse(stateJson) : {};
    mount(controlId, moduleName, state, windowName, contextPath);
  }
}

/** The `nodeType` of an element (`Node.ELEMENT_NODE`). */
const ELEMENT_NODE = 1;

/**
 * Whether the node is an element. Read from the node itself rather than by `instanceof HTMLElement`: an element
 * moved in from another window (a popup, a frame) is no instance of this window's HTMLElement, and the records of a
 * window being torn down are delivered when this window's globals may already be gone.
 */
function isElement(node: Node): node is Element {
  return node.nodeType === ELEMENT_NODE;
}

/**
 * Combined MutationObserver that auto-mounts newly added React controls
 * and auto-unmounts removed ones.
 */
function setupDOMObserver(): void {
  const observer = new MutationObserver((mutations) => {
    // Check for removed mounts first.
    // Only unmount entries that were directly mounted via mount() (root !== null).
    // Child contexts (root === null) are managed by their parent React tree and must
    // not be unmounted when their DOM element is temporarily removed (e.g. a snackbar
    // returning null from render).
    for (const mutation of mutations) {
      for (const removed of mutation.removedNodes) {
        if (isElement(removed)) {
          for (const id of mountedIn(removed)) {
            const entry = _mounts.get(id);
            if (entry !== undefined && entry.root !== null) {
              unmount(id);
            }
          }
        }
      }
    }

    // Check for newly added mount points.
    for (const mutation of mutations) {
      for (const added of mutation.addedNodes) {
        if (isElement(added)) {
          // The added node itself may be a mount point.
          if (added.hasAttribute(MOUNT_ATTRIBUTE)) {
            discoverAndMount(added.parentElement ?? document.body);
          } else {
            // Or it may contain mount points as descendants.
            if (added.querySelector(MOUNT_SELECTOR)) {
              discoverAndMount(added);
            }
          }
        }
      }
    }
  });

  observer.observe(document.body, { childList: true, subtree: true });
}

// Drag sources and drop targets work by touch as well.
installTouchDrag();

// Files dragged over the window are followed for the drop targets, and never replace the page.
installFileDrag();

// Start the DOM observer as soon as the DOM is ready.
if (document.readyState === 'loading') {
  document.addEventListener('DOMContentLoaded', setupDOMObserver);
} else {
  setupDOMObserver();
}

// Run initial discovery after all scripts have loaded (controls bundle must
// be registered before mount() can look up components).
window.addEventListener('load', () => discoverAndMount());
