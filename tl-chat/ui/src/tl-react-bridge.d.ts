declare module 'tl-react-bridge' {
  import type * as ReactTypes from 'react'

  export interface TLCellProps {
    controlId: string
    state: Record<string, unknown>
    config?: Record<string, unknown>
  }

  export const React: typeof ReactTypes

  export function register(
    name: string,
    component: ReactTypes.ComponentType<TLCellProps>,
  ): void

  /**
   * Renders a child control the server put into this control's state.
   *
   * A container element's Java control serializes each child it displays as `{controlId, module,
   * state}`; this component looks the module up, gives the child its own state store and SSE
   * subscription, and renders it. That is what lets a chat element host arbitrary configured view
   * elements - the steps of a `<presentation-pane>`, for one.
   */
  export const TLChild: ReactTypes.FC<{ control: unknown }>

  /**
   * Ends the view layer's fill chain for the children rendered inside: a child that fills resolves
   * its height against the element around them, and nothing further out reacts to it.
   */
  export const FillBarrier: ReactTypes.FC<{ children?: ReactTypes.ReactNode }>

  /**
   * Opens a keyboard scope for its children on the dispatcher's stack of scopes: the innermost
   * active scope binding a gesture handles it, the scopes around it only when none inside did.
   */
  export const KeyboardScopeProvider: ReactTypes.FC<{
    active?: () => boolean
    /** Whether the scope keeps every gesture from the scopes below it; may change while it is open. */
    modal?: boolean
    children?: ReactTypes.ReactNode
  }>

  /** Binds Escape to `onClose` in the enclosing keyboard scope. */
  export const EscapeToClose: ReactTypes.FC<{ onClose: () => void }>

  /**
   * Opens a keyboard scope of its own while `active` is true, binding each gesture of `bindings`
   * ("ESCAPE", "Ctrl+S") to its handler. Opened when it becomes active, the scope sits above every
   * scope already open, so the innermost open overlay answers the gesture first. A handler that
   * returns `false` declines and lets the scopes around it answer.
   */
  export function useStandaloneKeyboardScope(
    active: boolean,
    bindings: Record<string, () => boolean | void>,
  ): void

  export function useTLState(): Record<string, unknown>

  /** The control the component renders, with the store of its state; `null` outside a control. */
  export const TLControlContext: ReactTypes.Context<{
    store: { applyPatch(patch: Record<string, unknown>): void }
  } | null>

  /**
   * Listens to the patches the window's event stream addresses to `controlId`, each one as it
   * arrives. The id need not belong to a mounted control: the chat's frames travel under an id of
   * their own (`openChatStream`).
   */
  export function subscribe(controlId: string, listener: (patch: Record<string, unknown>) => void): void

  /**
   * The ref for a vertically scrolling element with the class `tl-scroll-area`: shows that its content
   * goes on above or below the visible part, also where the browser hides its scroll bar.
   */
  export function useScrollArea(): (element: HTMLElement | null) => void

  /** Whether the page is navigating away and must not talk to the server any more. */
  export function isPageLeaving(): boolean

  /** Loads the address into the window once every command sent so far has been answered. */
  export function leavePageWhenAnswered(url?: string): void

  /**
   * The address of the page of the application that the browser loads into this window for the click
   * on a link; `null` for a click on anything else, on a link to another site, to a place within the
   * page or to a file, one that opens a window or a tab, and one already handled.
   */
  export function followedPageLink(event: MouseEvent): string | null
  /** The value the tab keeps under the key, `null` where there is none, `undefined` without storage. */
  export function readTabStorage(key: string): string | null | undefined
  /** Keeps the value in the tab, for the pages loaded after this one. */
  export function writeTabStorage(key: string, value: string): void
  /** Forgets the value the tab keeps under the key. */
  export function removeTabStorage(key: string): void
  /** Lets a link of a text that leads out of the application open in a tab of its own. */
  export function openOutsideInOwnTab(link: Element): void
  /** The browsing context of a link that opens in a window or a tab of its own. */
  export const LINK_TARGET: string
  /** The relation of a page opened by such a link to the page it is opened from. */
  export const LINK_REL: string

  /**
   * Whether the key belongs to an input method composition (for example for Japanese), including the
   * Enter that ends it, which Safari reports after the end of the composition. A key handler leaves
   * such a key to the input method; a React handler passes `event.nativeEvent`.
   */
  export function isCompositionKey(event: KeyboardEvent): boolean

  /** Stops a listener `subscribe` added. */
  export function unsubscribe(controlId: string, listener: (patch: Record<string, unknown>) => void): void

  /**
   * The class name of a control's root element: the given classes the component brings itself,
   * followed by the `css-class` the view configured for this one element. Falsy entries are left out.
   */
  export function rootClassName(
    state: Record<string, unknown>,
    ...classes: (string | false | null | undefined)[]
  ): string

  /**
   * The parsed answer of a command: `success`, and the fields of the msgbuf message the command's
   * handler returned on the server (`ReactCommandAnswer`), read by the names both sides agree on.
   */
  export type CommandResponse = Record<string, unknown>

  /** Options of a command sent through the function {@link useTLCommand} hands out. */
  export interface CommandOptions {
    /** Whether the pending debounced field values are sent before the command; absent: `true`. */
    flushFields?: boolean
    /**
     * Whether an answer saying that the UI the command was sent from is outdated - the server no
     * longer knows this page, or the addressed control is no longer displayed - is dropped silently;
     * absent: `false`. For a command that only tidies up after something that is gone.
     */
    ignoreStaleUi?: boolean
    /**
     * Whether the command runs in the background; absent: `false`. A command the user does not wait
     * for - a report, a query the user keeps typing beside, a tidy-up - never locks the page while
     * it is processed.
     */
    background?: boolean
  }

  /** The {@link CommandOptions} of a background command. */
  export const BACKGROUND_COMMAND: Readonly<CommandOptions>

  /**
   * The {@link CommandOptions} of a report a control sends on its own about its own state: it runs in
   * the background, and means nothing once the server no longer displays the control.
   */
  export const BACKGROUND_REPORT: Readonly<CommandOptions>

  /**
   * The function that sends a command to the control the calling component renders, through the
   * window's FIFO command channel. It resolves with the command's answer, or with `undefined` when
   * the command failed or the page started leaving before its turn came; it never rejects.
   */
  export function useTLCommand(): (
    command: string,
    args?: Record<string, unknown>,
    options?: CommandOptions,
  ) => Promise<CommandResponse | undefined>

  /**
   * The function that uploads files to the control the calling component renders (`UploadHandler`
   * on the server). It resolves with the answer of the upload, or with `undefined` when the upload
   * failed or was not transmitted - a file larger than the control's `maxUploadSize` state is
   * refused before it is sent; it never rejects.
   */
  export function useTLUpload(): (formData: FormData) => Promise<CommandResponse | undefined>

  /**
   * The URL of the data the control the calling component renders serves (`DataProvider` on the
   * server), to which the caller appends `&key=…`.
   */
  export function useTLDataUrl(): string

  /**
   * Fetches data a control serves and saves it as a file of the user.
   *
   * @param onFailure Learns why the download failed: the server answered that there is no such data
   *        (`not-found`), or the data could not be fetched for another reason (`error`).
   * @returns Whether the data was fetched; `false` on an HTTP or network error.
   */
  export function downloadBlob(
    url: string,
    fileName: string,
    onFailure?: (failure: DownloadFailure) => void,
  ): Promise<boolean>

  export type DownloadFailure = 'not-found' | 'error'

  /**
   * The state of a badge: a count or short text, or a dot, in a color role, with the name a screen
   * reader gives it where the content does not say it itself.
   */
  export interface BadgeJson {
    /** What the badge shows: a count, the overflow `99+`, or a short text. Absent for a dot. */
    content: string
    /** Whether the badge is a dot marking the element without counting. */
    dot: boolean
    /** The color role. Absent means `'brand'`. */
    role: BadgeJson.Role
    /** The accessible name of a dot, or what a count counts. */
    label: string
  }

  export namespace BadgeJson {
    /** The color role of a badge. */
    export type Role = 'brand' | 'error' | 'warning' | 'success' | 'info'
  }

  /**
   * Draws the given badge through the part `Badge`, which a component library may replace.
   *
   * `alone`: the badge stands over the corner of an icon whose element is named by
   * {@link labelWithBadge}, so the badge itself is hidden from assistive technology.
   */
  export const StateBadge: ReactTypes.FC<{ badge: Partial<BadgeJson>; alone: boolean }>

  /** The accessible name of an element named by the given label and carrying the given badge. */
  export function labelWithBadge(
    label: string | undefined,
    badge: Partial<BadgeJson> | null | undefined,
  ): string | undefined

  /** The offset of a time zone from UTC in milliseconds, from a point in time on; the first of a list names none. */
  export interface UtcOffsetJson {
    offset: number
    from?: number
  }

  /**
   * What a clock shows at the given point in time in the time zone of the given offsets, in milliseconds counted as
   * if it showed UTC: to be read with the UTC getters of a `Date` and written with `timeZone: 'UTC'`.
   */
  export function wallClock(offsets: readonly UtcOffsetJson[], instant: number): number

  /** The visible height of the element in pixels; its component renders again whenever it changes. */
  export function useElementHeight(ref: ReactTypes.RefObject<HTMLElement | null>, active?: boolean): number

  /** The encoded theme image of the "previous" arrow, e.g. of a back button. */
  export const ICON_PREVIOUS: string

  /** The encoded theme image of a close button. */
  export const ICON_CLOSE: string

  /**
   * The texts of the given i18n keys in the language of the session, each falling back to the
   * default given with it until the translations have arrived.
   */
  export function useI18N<K extends string>(keys: Record<K, string>): Record<K, string>

  /** The encoded theme image of a stop, e.g. of a running task. */
  export const ICON_STOP: string

  /** The encoded theme image of the edit of a sent text in place. */
  export const ICON_EDIT: string

  /** The encoded theme image of the send of a text. */
  export const ICON_SEND: string

  /** The encoded theme image rating an answer as good. */
  export const ICON_RATE_GOOD: string

  /** The encoded theme image rating an answer as bad. */
  export const ICON_RATE_BAD: string

  /** The encoded theme image of the regeneration of a result. */
  export const ICON_REGENERATE: string

  /** The encoded theme image scrolling a growing list to its newest entry. */
  export const ICON_SCROLL_TO_END: string

  /** The props of the part `Button`, as far as this bundle draws buttons through it. */
  export interface ButtonPartProps {
    /** Receives the drawn element. */
    ref?: ((instance: HTMLElement | null) => void) | { current: HTMLElement | null } | null
    /** The label; the accessible name, also when the button does not show it. */
    label?: string
    /** The icon, an encoded theme image. */
    image?: string
    display: 'icon-only' | 'icon-label' | 'label-only'
    appearance: 'primary' | 'secondary' | 'ghost' | 'link' | 'menu-item'
    /** Whether the button triggers a destructive action. */
    danger?: boolean
    /** Whether a button showing its icon alone is drawn small. */
    small?: boolean
    /** The pressed state of a toggle; absent for a button that is no toggle. */
    checked?: boolean
    disabled?: boolean
    /** An explicit tooltip, shown whatever the button shows. */
    tooltip?: string
    /** The badge, part of the accessible name. */
    badge?: Partial<BadgeJson> | null
    /** Classes marking the part; they carry no layout. */
    className?: string
    onClick?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    /** Called when a pointer goes down on the button, e.g. to arm the drag of what it is the handle of. */
    onPointerDown?: (event: ReactTypes.PointerEvent<HTMLElement>) => void
    [attribute: `aria-${string}`]: string | number | boolean | undefined
    [attribute: `data-${string}`]: string | number | boolean | undefined
  }

  /** The props of the part `TextInput`, as far as this bundle draws text inputs through it. */
  export interface TextInputPartProps {
    value: string
    type?: 'text' | 'search'
    /** The icon inside the box ahead of the text, an encoded theme image. */
    icon?: string
    placeholder?: string
    autoFocus?: boolean
    className?: string
    onChange?: (value: string) => void
    onKeyDown?: (event: ReactTypes.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => void
    [attribute: `aria-${string}`]: string | number | boolean | undefined
  }

  /** An entry of the part `Listbox`. */
  export interface ListboxEntry {
    /** The ID of the drawn entry, which `aria-activedescendant` of the controlling element names. */
    id: string
    label: string
    /** The icon before the label, hidden from assistive technology. */
    icon?: ReactTypes.ReactNode
    /** The quiet second line below the label, the accessible description of the entry. */
    description?: string
  }

  /**
   * The props of the part `Listbox`: a list of entries floating at an element, one of which may be active, from
   * which the user picks one. It never takes the focus: the element controlling it keeps it and names the active
   * entry by `aria-activedescendant`.
   */
  export interface ListboxPartProps {
    /** The ID of the list, which `aria-controls` of the controlling element names. */
    id: string
    anchor: Element | null
    /** The side of the anchor the list prefers, moving to the other side where it does not fit; default below. */
    placement?: PopoverPlacement
    entries: readonly ListboxEntry[]
    activeIndex?: number
    onPick: (index: number) => void
    onActivate?: (index: number) => void
    /** Called for a press outside the list and its anchor. */
    onDismiss?: () => void
    className?: string
    [attribute: `aria-${string}`]: string | number | boolean | undefined
  }

  /** The encoded theme image of adding an entry. */
  export const ICON_ADD: string

  /** The encoded theme image of a file, e.g. on the chip of an attached file. */
  export const ICON_FILE: string

  /** The encoded theme image undoing the last change. */
  export const ICON_UNDO: string

  /** The encoded theme image of the improvement of a text the user wrote. */
  export const ICON_IMPROVE: string

  /** The attributes giving an element the tooltip `text`; none for an empty text. */
  export function tooltipProps(text?: string | null): Record<string, string>

  /**
   * Whether the target lies on an interactive element (a button, a link, a field, an element with such a role)
   * within the surface, the surface itself not counted: a gesture of the surface leaves such an element alone.
   */
  export function isInteractiveWithin(target: EventTarget | null, surface: Element): boolean

  /** Whether a click on the element ends a text selection within it: the user marked text, not pressed it. */
  export function endsTextSelection(element: Element): boolean

  /** What opening an element offers: the name it is announced under, whether it is refused, the text explaining it. */
  export interface ActivationAction {
    label: string
    disabled: boolean
    tooltip?: string | null
  }

  /** Attributes and handlers an element spreads onto itself to be opened. */
  export interface ActivationProps {
    className?: string
    onClick?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    onDoubleClick?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    onMouseDown?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    onKeyDown?: (event: ReactTypes.KeyboardEvent<HTMLElement>) => void
    [tooltipAttr: string]: unknown
  }

  /**
   * The attributes and handlers making an element openable: in mode `click` a click anywhere on it opens it, except
   * one on interactive content in it or one that ends a text selection.
   */
  export function activationProps(
    action: ActivationAction | null | undefined,
    activate: () => void,
    mode: 'click' | 'double',
    enabled?: boolean,
  ): ActivationProps

  /**
   * The name and keyboard operation of an element a click opens: a button out of sight but in the tab order, a
   * direct child of the element, which shows the focus ring for it.
   */
  export const ActivationButton: ReactTypes.FC<{ action: ActivationAction; activate: () => void; enabled?: boolean }>

  /** The kind of surface a menu trigger opens, the value of its `aria-haspopup`. */
  export type MenuTriggerPopup = 'menu' | 'listbox' | 'tree' | 'grid' | 'dialog'

  /** The props of the part `MenuTrigger`: the button opening a menu or another surface anchored to it. */
  export interface MenuTriggerPartProps {
    /** Receives the drawn element, the anchor of the surface. */
    ref?: ((instance: HTMLButtonElement | null) => void) | { current: HTMLButtonElement | null } | null
    appearance: 'primary' | 'secondary' | 'ghost' | 'link' | 'menu-item'
    /** Whether the surface of the trigger is open. */
    expanded: boolean
    /** The kind of surface the trigger opens, `menu` if not given. */
    haspopup?: MenuTriggerPopup
    /** The label; the accessible name of an icon-only trigger. */
    label?: string
    /** The icon of an icon-only trigger, an encoded theme image. */
    icon?: string
    /** Whether a trigger showing its icon alone is drawn small. */
    small?: boolean
    /** Free content of the trigger, drawn instead of label and icon. */
    children?: ReactTypes.ReactNode
    /** Classes marking the part; they carry no layout. */
    className?: string
    onClick?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    [attribute: `aria-${string}`]: string | number | boolean | undefined
    [attribute: `data-${string}`]: string | number | boolean | undefined
  }

  /** The props of the part `DisclosureToggle`: the button showing or hiding content belonging to it. */
  export interface DisclosureTogglePartProps {
    /** Whether the content of the toggle is shown. */
    expanded: boolean
    /** The accessible name and tooltip: what pressing it does. */
    label: string
    /** Where the content opens from the toggle; absent: `below`. */
    opens?: 'below' | 'end'
    disabled?: boolean
    /** Classes marking the part; they carry no layout. */
    className?: string
    onClick?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    [attribute: `aria-${string}`]: string | number | boolean | undefined
    [attribute: `data-${string}`]: string | number | boolean | undefined
  }

  /** The props of the part `Checkbox`: a box that is ticked, or a switch that is flipped. */
  export interface CheckboxPartProps {
    /** Whether the box is ticked, the switch on. */
    checked: boolean
    /** The shape; absent: `checkbox`. */
    display?: 'checkbox' | 'switch'
    /** The label beside the box, which names it. */
    label?: ReactTypes.ReactNode
    disabled?: boolean
    /** Classes marking the part; they carry no layout. */
    className?: string
    /** Called when the checkbox is pressed, with the state it asks for. */
    onChange?: (checked: boolean) => void
    [attribute: `aria-${string}`]: string | number | boolean | undefined
    [attribute: `data-${string}`]: string | number | boolean | undefined
  }

  /** The color role of a value, e.g. of a chip. */
  export type ColorRole = 'neutral' | 'brand' | 'error' | 'warning' | 'success' | 'info'
    | 'category-1' | 'category-2' | 'category-3' | 'category-4'
    | 'category-5' | 'category-6' | 'category-7' | 'category-8'

  /**
   * The props of the part `Chip`: a compact, rounded value. Without `onClick` it only shows its value;
   * with `onClick` it is a button running an action; with `onRemove` it offers to remove its value.
   */
  export interface ChipPartProps {
    /** The label: a text, or content. */
    label: ReactTypes.ReactNode
    /** A second, less prominent text after the label. */
    detail?: string
    /** The icon ahead of the label, an encoded theme image. */
    icon?: string
    /** The color role; absent: the plain look. */
    colorRole?: ColorRole
    disabled?: boolean
    tooltip?: string
    /** Classes marking the part; they carry no layout. */
    className?: string
    /** Called when a chip running an action is pressed. */
    onClick?: (event: ReactTypes.MouseEvent<HTMLElement>) => void
    /** Called when the value of the chip is to be removed. */
    onRemove?: (event: ReactTypes.SyntheticEvent<HTMLElement>) => void
    /** The accessible name and tooltip of the means removing the value; required with `onRemove`. */
    removeLabel?: string
    [attribute: `aria-${string}`]: string | number | boolean | undefined
    [attribute: `data-${string}`]: string | number | boolean | undefined
  }

  /** The props of the part `Spinner`: a turning ring showing that something is going on. */
  export interface SpinnerPartProps {
    /** The size; absent: `medium`. */
    size?: 'small' | 'medium'
    /** The accessible name; absent: the spinner is decoration. */
    label?: string
    /** Classes marking the part; they carry no layout. */
    className?: string
  }

  /** The props of the part `CopyButton`: the button copying a text to the clipboard. */
  export interface CopyButtonPartProps {
    /** The text copied. */
    text: string
    /** The name of the button. */
    label: string
    /** What is announced after a successful copy. */
    copiedLabel: string
    /** What is announced, and shown as tooltip, where the text could not be copied. */
    failedLabel: string
    /** Classes marking the part; they carry no layout. */
    className?: string
  }

  /** The drawing of a part, which a component library may replace. */
  export function usePart(name: 'Button'): ReactTypes.FC<ButtonPartProps>
  export function usePart(name: 'MenuTrigger'): ReactTypes.FC<MenuTriggerPartProps>
  export function usePart(name: 'DisclosureToggle'): ReactTypes.FC<DisclosureTogglePartProps>
  export function usePart(name: 'Checkbox'): ReactTypes.FC<CheckboxPartProps>
  export function usePart(name: 'Chip'): ReactTypes.FC<ChipPartProps>
  export function usePart(name: 'Spinner'): ReactTypes.FC<SpinnerPartProps>
  export function usePart(name: 'CopyButton'): ReactTypes.FC<CopyButtonPartProps>
  export function usePart(name: 'TextInput'): ReactTypes.FC<TextInputPartProps>
  export function usePart(name: 'Listbox'): ReactTypes.FC<ListboxPartProps>

  /** Renders `children` into `container`, outside the element tree around it (React's `createPortal`). */
  export function createPortal(children: ReactTypes.ReactNode, container: Element, key?: string | null): ReactTypes.ReactPortal

  /**
   * The mark of a surface floating at an anchor: a modal surface around the anchor accepts the focus in it, and a
   * press in it is no press outside the surface it was opened from.
   */
  export const anchoredOverlayProps: Record<string, string>

  /**
   * The mark of the element of a component that takes the focus when the server asks to focus the
   * control, instead of the first form field of the control.
   */
  export const focusTargetProps: Record<string, string>

  /**
   * Keeps the focus in a modal surface while it is active: moves it in, wraps the Tab key at its ends and gives the
   * focus back afterwards - to the element `restoreTo` answers, else to the one that had it before. `beneath` puts
   * the surface under the modal ones already open.
   */
  export function useFocusTrap(
    active: boolean,
    ref: { current: HTMLElement | null },
    mode?: 'field' | 'first' | 'container' | ((container: HTMLElement) => HTMLElement | null),
    options?: { restoreTo?: () => HTMLElement | null; beneath?: boolean },
  ): void

  /** The first visible element in `container` that takes the focus, or `null`. */
  export function firstFocusable(container: HTMLElement, fieldsOnly?: boolean): HTMLElement | null

  /**
   * The position of a floating surface at its anchor. With `hover`, the pointer resting on the anchor asks to open
   * the surface and the pointer leaving anchor and surface asks to close it.
   */
  export function usePopover(options: {
    open: boolean
    anchor: PopoverAnchor | null
    placement?: PopoverPlacement
    hover?: { onOpenChange: (open: boolean) => void }
  }): { setFloating: (el: HTMLElement | null) => void; style: ReactTypes.CSSProperties }

  /**
   * The shell of a floating surface: placed at its anchor, closed by Escape and a press outside, the focus moved
   * into it when it opens and given back when it closes (closed with Escape: to the anchor).
   */
  export function usePopupSurface<T extends HTMLElement = HTMLDivElement>(options: {
    open: boolean
    anchor: PopoverAnchor | null
    placement?: PopoverPlacement
    onClose: () => void
    initialFocus: 'first' | 'field' | 'container' | ((surface: HTMLElement) => HTMLElement | null)
    trapFocus?: boolean
    layoutKey?: unknown
  }): { surfaceRef: ReactTypes.RefObject<T | null>; setRefs: (element: T | null) => void; style: ReactTypes.CSSProperties }

  /** The encoded theme image of the "next" arrow, e.g. the chevron of a row opening a page of a menu. */
  export const ICON_NEXT: string

  /** The encoded theme image of a search, the magnifier. */
  export const ICON_SEARCH: string

  /**
   * A text of another party, or one somebody is about to approve, as plain text in which every
   * invisible character is named where it stands (`U+202E`).
   */
  export const VisibleText: ReactTypes.FC<{ text: string }>

  /** The given text as `VisibleText` shows it, for a place that takes text only, such as a tooltip. */
  export function visibleString(text: string): string

  /** Names the invisible characters in the text nodes below a node that React does not render. */
  export function markInvisibleText(root: Node): void

  /** The text below an element as it was before `markInvisibleText`. */
  export function unmarkedText(element: Element): string

  /** The path the application is deployed under, e.g. `/my-app`; empty for the root. */
  export function getContextPath(): string

  /** Draws an encoded theme image (`css:<classes>` or an image URL), hidden from assistive technology. */
  export const ThemeIcon: ReactTypes.FC<{ encoded: string; className?: string }>

  /** Where a floating surface stands: at an element, or at a point of the viewport. */
  export type PopoverAnchor = Element | { x: number; y: number; height?: number }

  /** The side of the anchor a floating surface stands on, and its alignment along that side. */
  export type PopoverPlacement =
    | 'top' | 'top-start' | 'top-end'
    | 'bottom' | 'bottom-start' | 'bottom-end'
    | 'left' | 'left-start' | 'left-end'
    | 'right' | 'right-start' | 'right-end'

  /**
   * The one menu of the UI: a `tl-popover tl-menu` portaled to the body, placed at its anchor, closed on Escape and on
   * a press outside, the focus on its first focusable element while open and back where it was (closed with Escape:
   * on the anchor) afterwards. The arrows, Home and End move the focus over its entries.
   */
  export const Menu: ReactTypes.FC<{
    open: boolean
    anchor: PopoverAnchor | null
    onClose: () => void
    placement?: PopoverPlacement
    id?: string
    className?: string
    style?: ReactTypes.CSSProperties
    /** Called before the arrows move the focus; a key it handles it marks with `preventDefault`. */
    onKeyDown?: (e: ReactTypes.KeyboardEvent) => void
    layoutKey?: unknown
    children: ReactTypes.ReactNode
  }>

  /**
   * An entry of a menu: `current` marks the alternative in force, `checked` makes it a switch (menuitemcheckbox),
   * `description` is a second line below the label and the entry's accessible description, `leading` stands before
   * the label, `trailing` after it.
   */
  export const MenuItem: ReactTypes.FC<{
    id?: string
    icon?: string
    label: string
    description?: string
    disabled?: boolean
    current?: boolean | 'page'
    checked?: boolean
    danger?: boolean
    className?: string
    leading?: ReactTypes.ReactNode
    labelClassName?: string
    trailing?: ReactTypes.ReactNode
    tooltip?: string
    onSelect: () => void
  }>

  /** A heading between the entries of a menu. */
  export const MenuHeader: ReactTypes.FC<{ label: string }>

  /** The line between two sections of a menu. */
  export const MenuSeparator: ReactTypes.FC

  /** The pages of a menu, see {@link useMenuPages}. */
  export interface MenuPages {
    /** The ID of the page that shows, `null` on the first level. */
    page: string | null
    openPage: (pageId: string) => void
    goBack: () => void
    rowId: (pageId: string) => string
    /** The properties of a row opening the given page, to spread on its MenuItem. */
    rowProps: (pageId: string) => { id: string; className: string; onSelect: () => void }
    /** The properties for the Menu. */
    menuProps: {
      id: string
      style: ReactTypes.CSSProperties | undefined
      onKeyDown: (e: ReactTypes.KeyboardEvent) => void
      layoutKey: string | null
    }
    /** The content of the menu for the level shown; on a page with the way back titled `title`. */
    level: (entries: ReactTypes.ReactNode, title?: string) => ReactTypes.ReactNode
  }

  /**
   * The pages of a menu: a level behind a row of the first level, in the same menu at the same place. Opening a page
   * focuses its entry in force, else its first entry; ArrowRight on a row opens its page; ArrowLeft, Escape and the way
   * back go back, the focus on the row the page was opened from.
   */
  export function useMenuPages(options: {
    open: boolean
    id?: string
    hasPage?: (pageId: string) => boolean
  }): MenuPages

  /** The trigger of a floating surface: a click toggles it, and it announces the kind of surface and its state. */
  export function usePopupTrigger(
    open: boolean,
    setOpen: (open: boolean) => void,
    kind: 'menu' | 'dialog',
  ): { onClick: () => void; expanded: boolean; haspopup: 'menu' | 'dialog' }

  /** An edge or corner of a surface, by compass direction (`n` is the top edge, `nw` the top left corner). */
  export type ResizeEdge = 'n' | 'ne' | 'e' | 'se' | 's' | 'sw' | 'w' | 'nw'

  /** A size in pixels. */
  export interface ResizeSize {
    width: number
    height: number
  }

  /** How far the top left corner of a surface moved during a drag, in pixels. */
  export interface ResizeOffset {
    x: number
    y: number
  }

  /** What stays in place while a surface is resized. */
  export type ResizeAnchor = 'opposite' | 'center'

  /** See `ResizeGestureOptions` of the real bridge. */
  export interface ResizeGestureOptions {
    surface: ReactTypes.RefObject<HTMLElement | null>
    edges: readonly ResizeEdge[]
    minSize: ResizeSize | ((edge: ResizeEdge) => ResizeSize)
    maxSize: (edge: ResizeEdge) => ResizeSize
    anchor?: ResizeAnchor
    onStart?: (rect: DOMRect, anchor: ResizeAnchor) => void
    onMove?: (size: ResizeSize, offset: ResizeOffset) => void
    onResize: (size: ResizeSize) => void
    onCancel?: () => void
    onReset: () => void
  }

  /** The props of the element that is the handle of one edge. */
  export interface ResizeHandleProps {
    'data-tl-edge': ResizeEdge
    onPointerDown: (event: ReactTypes.PointerEvent) => void
    onDoubleClick: () => void
  }

  /** What `useResizeGesture` hands back. */
  export interface ResizeGesture {
    size: ResizeSize | null
    setSize: (size: ResizeSize | null) => void
    handles: Array<{ edge: ResizeEdge; props: ResizeHandleProps }>
  }

  /**
   * Lets the user resize a surface by dragging the handles of its edges and corners: the hook of the
   * bridge that the engine's windows use as well.
   */
  export function useResizeGesture(options: ResizeGestureOptions): ResizeGesture

  /** The `ref` of a bar that takes the focus when the toolbar in it leaves with its last command. */
  export function useBarFocus(
    controlId: string,
    target?: () => HTMLElement | null,
  ): (element: HTMLElement | null) => void

  /** The display class of the browser window: `compact` on a small screen, `regular` otherwise. */
  export function useDisplayClass(): 'compact' | 'regular'

  /**
   * Gives the components inside a display class instead of the one of the window, and tells the style sheets by an
   * element around them that takes no part in the layout.
   */
  export const DisplayClassProvider: ReactTypes.FC<{
    value: 'compact' | 'regular'
    children?: ReactTypes.ReactNode
  }>

  /** The places of a head. */
  export type HeadPlace = 'start' | 'title' | 'end'

  /** A head an element can put the parts of its own one into. */
  export interface Head {
    readonly places: Readonly<Record<HeadPlace, HTMLElement | null>>
    readonly holdTitle: () => () => void
  }

  /** The state of a bar that takes the head of the element directly below it. */
  export interface HeadBarHost {
    /** The head to offer to the content. */
    readonly head: Head
    /** Whether the content gives the title. */
    readonly titled: boolean
    /** Whether the element stands in the bar. */
    readonly contains: (element: Node | null) => boolean
    readonly placeRefs: Readonly<Record<HeadPlace, (element: HTMLElement | null) => void>>
    readonly partRefs: Readonly<Record<HeadPlace, (element: HTMLElement | null) => void>>
  }

  /** Makes the calling component a receiver: it renders a `HeadBar` and offers its head with `HeadOffer`. */
  export function useHeadBar(): HeadBarHost

  /** The bar of a receiver: the way back, the title while the content gives none, and the commands of the receiver. */
  export const HeadBar: ReactTypes.FC<{
    bar: HeadBarHost
    within?: Head | null
    barRef?: (element: HTMLElement | null) => void
    className?: string
    start?: ReactTypes.ReactNode
    title?: string | null
    end?: ReactTypes.ReactNode
  }>

  /** Offers a head to the control with the ID `to`, and to no other one inside; `null` offers none. */
  export const HeadOffer: ReactTypes.FC<{ head: Head | null; to: string; children?: ReactTypes.ReactNode }>

  /** The head offered to the control with the given ID, `null` for none: the control then draws its own. */
  export function useOfferedHead(controlId: string): Head | null

  /** Declares that the calling component gives the title of the head. */
  export function useHeadTitle(head: Head | null, titled: boolean): void

  /** Renders its children in a place of the given head. */
  export const HeadPart: ReactTypes.FC<{ head: Head; place: HeadPlace; children?: ReactTypes.ReactNode }>

  /** The name of what is shown, as a title in a head: a heading on one line. */
  export const HeadName: ReactTypes.FC<ReactTypes.HTMLAttributes<HTMLHeadingElement>>

  /** The size of the browser window, updated when it is resized. */
  export function useViewportSize(): { width: number; height: number }

  /**
   * The CSS value of a configured size: a size in percent is a share of the browser window, any
   * other size is used as it is.
   */
  export function viewportLength(size: string, axis: 'width' | 'height'): string

  /** What `startPointerDrag` reports; see `PointerDragOptions` of the real bridge. */
  export interface PointerDragOptions {
    cursor?: string
    threshold?: number
    axis?: 'x' | 'y'
    onMove: (event: PointerEvent, dragged: boolean) => void
    onEnd?: (event: PointerEvent, dragged: boolean) => void
    onCancel?: () => void
  }

  /**
   * The press-drag-release gesture of a drag handle, captured to the element the press happened on.
   * Escape and a pointer that goes away without a release cancel it.
   */
  export function startPointerDrag(start: ReactTypes.PointerEvent, options: PointerDragOptions): void

  /** How far a finger may move and still tap, in pixels. */
  export const PRESS_SLOP_PX: number

  /** What a key does to the size of the area before a separator. */
  export type SeparatorMove = { to: 'step'; steps: number } | { to: 'min' } | { to: 'max' }

  /**
   * The move a key makes on a separator - between areas side by side (`vertical`) the arrow keys left and
   * right, mirrored from right to left, and Home and End -, `null` for any other key.
   */
  export function separatorMove(
    key: string,
    orientation: 'horizontal' | 'vertical',
    element: Element | null,
  ): SeparatorMove | null

  /** The length one arrow key moves a separator by, in pixels. */
  export function separatorStep(element: Element | null): number

  /** The size of the area before a separator after the move, within its smallest and largest size. */
  export function movedSize(size: number, move: SeparatorMove, min: number, max: number, step: number): number

  /** Whether the content of the given element runs from right to left. */
  export function isRightToLeft(element: Element): boolean

  /** The pixel value of a length token at the given element, or the fallback without one. */
  export function tokenPx(element: Element | null, name: string, fallback: number): number
}
