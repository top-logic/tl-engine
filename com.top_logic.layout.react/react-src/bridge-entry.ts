// Bridge API
export { register, replace, getComponent, getRegisteredComponent } from './bridge/registry';
export { registerRootWrapper, DEFAULT_ROOT_WRAPPER_ORDER } from './bridge/root-wrapper';
export type { RootWrapper, RootWrapperOptions } from './bridge/root-wrapper';
export { connect, expectEvents, subscribe, unsubscribe } from './bridge/sse-client';
export {
  MOUNT_ATTRIBUTE,
  findMountPoint,
  mount,
  mountField,
  unmount,
  discoverAndMount,
  isMountedControl,
  useTLState,
  useTLCommand,
  useGuardedCommand,
  useTLUpload,
  useTLDataUrl,
  useTLFieldValue,
  useTLTypingField,
  createChildContext,
  TLControlContext,
  KeyboardScopeProvider,
  useKeyboardBinding,
  useStandaloneKeyboardScope,
  useFocusTrap,
  EscapeToClose,
  VALUE_DEBOUNCE_MS,
} from './bridge/tl-react-bridge';
export type { TLTypingField, TLTypingFieldOptions, GuardedCommandOptions } from './bridge/tl-react-bridge';
export { isCommandRunning, runCommandOnce } from './bridge/command-guard';
// Whether a key belongs to an input method composition, including the Enter that ends it, which
// Safari reports after the end of the composition: a control's own key handler leaves such a key alone.
export { isCompositionKey } from './bridge/keyboard-dispatcher';
// The display of a key gesture (tooltip, menu entry, aria-keyshortcuts), `Ctrl` being the command key of the platform.
export { formatGesture, ariaKeyShortcuts, useFormatGesture, useKeyNames, KEY_NAME_TEXTS } from './bridge/gesture-format';
export { isApplePlatform, isCommandKeyHeld } from './bridge/platform';
// The overview of the keyboard shortcuts of the page.
export { showShortcuts, closeShortcuts } from './bridge/shortcuts';
export { activeShortcuts, addBinding, globalScope } from './bridge/keyboard-dispatcher';
export type { ActiveShortcut, ShortcutGroup, BindingDescription } from './bridge/keyboard-dispatcher';
export type { CommandModifiers } from './bridge/platform';
export { useUncontrolledFieldSync } from './bridge/uncontrolled-field';
export type { UncontrolledFieldSync, UncontrolledFieldSyncOptions } from './bridge/uncontrolled-field';
export { ANCHORED_OVERLAY_ATTR, anchoredOverlayProps, anchoredOverlayOf, firstFocusable, nextFocusable, tabStops, isBehindTrap } from './bridge/focus-trap';
export { FOCUS_TARGET_ATTR, focusTargetProps, useFocusEntry } from './bridge/focus-request';
export { TOOLTIP_ATTR, TOOLTIP_WHEN_ATTR, WHEN_TRUNCATED, TOOLTIP_WHEN_CLIPPED, tooltipProps } from './bridge/tooltip-host';
export { BACKGROUND_COMMAND, BACKGROUND_REPORT, CMD_COMMIT, CMD_SUBMIT, CMD_VALUE_CHANGED, CMD_VALUE_TYPED, answeredEventsDelivered, leavePageWhenAnswered, registerPendingFlush, unregisterPendingFlush } from './bridge/command-channel';
export type { CommandArguments, CommandOptions, CommandResponse } from './bridge/command-channel';
export { pushLocalStep } from './bridge/route-sync';
export { readTabStorage, removeTabStorage, writeTabStorage } from './bridge/tab-storage';
export { followedPageLink, openOutsideInOwnTab, outsideLinksInOwnTab } from './bridge/page-link';
export { isPageLeaving, leavePage, onPageLeave, reloadForStaleUi } from './bridge/page-leave';
export { FieldLabelContext, fieldLabel, fieldInputId, useFieldLabelProps, useElementLabel, focusFieldInput } from './bridge/field-label';
export type { FieldLabel, FieldLabelProps } from './bridge/field-label';
export { FieldResetContext, useFieldOffersReset } from './bridge/field-reset';
export { FieldExplanation, explanationTooltip, EXPLANATION_ICON } from './bridge/field-explanation';
export type { FieldExplanationProps } from './bridge/field-explanation';
export { CompactFieldMessages } from './bridge/field-messages';
export type { CompactFieldMessagesProps, FieldMessage } from './bridge/field-messages';
export { useDiscardInput } from './bridge/discard-input';
export type { DiscardInputOptions } from './bridge/discard-input';
export { FormLayoutContext, useFormLayout } from './bridge/form-layout';
export type { FormLayout } from './bridge/form-layout';
export { useTabList } from './bridge/tab-list';
export type { TabProps, PanelProps, TabListOptions } from './bridge/tab-list';
export { TabStrip, SCROLL_START_KEY, SCROLL_END_KEY } from './bridge/TabStrip';
export type { TabStripProps } from './bridge/TabStrip';
export { MORE_ABOVE, MORE_BELOW, useScrollArea } from './bridge/scroll-area';
export { useScrollStrip, useWheelScroll, wheelScrollDelta, stripOverflow, revealScrollStart, pageScrollStart, isRightToLeft, prefersReducedMotion, EDGE_START, EDGE_END, NO_INSETS, PAGE_FRACTION, WHEEL_LINE_WIDTH } from './bridge/scroll-strip';
export type { StripEdge, StripGeometry, StripExtent, StripInsets, StripOverflow, ScrollStrip, ScrollStripOptions, WheelInput } from './bridge/scroll-strip';
export { Menu, MenuItem, MenuHeader, MenuIdentity, MenuSeparator, useEscapeClose, useRovingMenu, useMenuFocusKept, useMenuPages, menuItemClassName } from './bridge/menu';
export type { MenuProps, MenuPagesOptions, MenuPages } from './bridge/menu';
export { ButtonDefaults, useButtonDefaults, ToolbarKeepsLabels, menuItemProps } from './bridge/button-defaults';
export { MENU_TRIGGER_ATTR, popupAnchorOf, displayedAnchor } from './bridge/menu-trigger';
export type { ButtonAppearance, ButtonDefaultsValue } from './bridge/button-defaults';
export { useMenuTarget, useMenuTargetRegion, REPORTS_CONTEXT_MENU, MENU_TARGET_STATE } from './bridge/menu-target';
export { isContextMenuKey } from './bridge/context-menu-key';
export type { MenuPoint, MenuTargetValue, MenuTargetRegion } from './bridge/menu-target';
export { registerPart, replacePart, usePart, buttonPartAttributes, buttonLinkAttributes, buttonKeyHint, tooltipWithKey } from './bridge/parts';
export { badgePartProps, badgeName, labelWithBadge } from './bridge/parts';
export { StateBadge } from './bridge/StateBadge';
export type {
  PartProps,
  PartName,
  PartComponent,
  PartAttributes,
  PartRef,
  ButtonPartProps,
  ButtonDisplay,
  MenuTriggerPartProps,
  MenuTriggerPopup,
  DisclosureTogglePartProps,
  DisclosureDirection,
  CheckboxPartProps,
  CheckboxDisplay,
  FieldValidation,
  TextInputPartProps,
  TextInputType,
  TextInputMode,
  FieldValuePartProps,
  ChipPartProps,
  ColorRole,
  BadgePartProps,
  AvatarPartProps,
  AvatarSize,
  DividerPartProps,
  DividerOrientation,
  DividerLabelPosition,
  DividerInset,
  SkeletonPartProps,
  SkeletonShape,
  ProgressBarPartProps,
  SpinnerPartProps,
  SpinnerSize,
  ListboxPartProps,
  ListboxEntry,
  CopyButtonPartProps,
  MonthGridPartProps,
  TimeBandsPartProps,
  TimeBandsLabels,
  TimeOfDay,
  HourCycle,
  CardPartProps,
} from './bridge/parts';
export {
  useSuggestions, applySuggestion, CMD_SUGGEST, ARG_SUGGEST_TEXT, ARG_SUGGEST_CARET, SUGGEST_DEBOUNCE_MS,
} from './bridge/suggestions';
export type { Suggestions, SuggestionsOptions, SuggestionsAnswer, ComboboxAttributes } from './bridge/suggestions';
export { OptionValues, OPTION_TOOLTIP_PREFIX, optionTooltipProps, valueBlocks, ValuesLead, ValuesBreak, GROUP_SEPARATOR_CLASS } from './bridge/option-values';
export type { OptionGroups, ValueBlock } from './bridge/option-values';
export type { OptionDescriptor } from './bridge/option-values';
export { ORIENTATION_HORIZONTAL, OptionGroupBlock, optionBlocks, optionGroupsClass } from './bridge/option-groups';
export type { IndexedOption, OptionBlock } from './bridge/option-groups';
export { radioArrowTarget, useRadioSegments } from './bridge/radio-segments';
export type { RadioSegments, RadioSegmentsOptions } from './bridge/radio-segments';
export { moveItem, usePendingValue } from './bridge/pending-value';
export type { PendingValue } from './bridge/pending-value';
export { ARG_TEXT, CMD_ENTER_TEXT, useChoiceValue } from './bridge/choice-value';
export type { ChoiceValue } from './bridge/choice-value';
export { writeDragPayload, runningDrag, onDragEnd, afterDragImage, readDragPayload, dragKindAccepted, kindAccepted, dragModes, flatZoneSplit, treeZoneSplit, dropItemAt, dropZoneAt, boundaryAt, DROP_MODE_ORDERED, DROP_MODE_ONTO, DROP_MODE_CONTROL, DROP_ARG_TARGET_KEY, DROP_ARG_ZONE, DROP_ARG_REGION, DROP_ARG_X, DROP_ARG_Y, DROP_MARKER_STATE, putDropPoint, dropSquareOf } from './bridge/drag-drop';
export type { TLDragPayload, TLDropZone, TLDropMarker, TLZoneSplit, TLRunningDrag, TLDragStart, TLDropPoint } from './bridge/drag-drop';
export { DropHint, NO_DRAG_IMAGE } from './bridge/drop-hint';
export type { DropVerdict, HintAnchor } from './bridge/drop-hint';
// Files dragged from outside the browser: the hook connecting a control as their target.
export { useFileDrop, WHOLE_CONTROL } from './bridge/file-drop';
export type { FileDrop, FileDropPlace, FileDropPlaceAt } from './bridge/file-drop';
export { FILES_TRANSFER_TYPE } from './bridge/file-drag';
export { startPointerDrag, DRAG_SHIELD_CLASS } from './bridge/pointer-drag';
export {
  ACTIVATABLE_CLASS, ACTIVATION_ACTION_CLASS, ActivationButton, ActivationOpenButton, activationProps,
  endsTextSelection,
} from './bridge/activatable';
export type {
  ActivationAction, ActivationButtonProps, ActivationMode, ActivationOpenButtonProps, ActivationProps,
} from './bridge/activatable';
export { COVER_ATTR, INTERACTIVE_SELECTOR, isInteractiveWithin, isInteractiveTarget, isOperableTarget, isLinkTarget, isRepeatedClick, operableSelector } from './bridge/interactive';
export { ATTR_LONG_PRESS, LONG_PRESS_EVENT, PRESS_SLOP_PX } from './bridge/touch-drag';
export type { PointerDragOptions } from './bridge/pointer-drag';
export { useResizeGesture, RESIZE_EDGES, RESIZE_EDGE_ATTR, RESIZE_CURSORS } from './bridge/resize-gesture';
export { useViewportSize, viewportLength } from './bridge/viewport-size';
export type { ViewportSize } from './bridge/viewport-size';
export type {
  ResizeEdge, ResizeSize, ResizeOffset, ResizeAnchor, ResizeGestureOptions, ResizeHandleProps, ResizeGesture,
} from './bridge/resize-gesture';
export { useCloseOnOutsidePress, pressClosedSurface } from './bridge/outside-press';
export type { InsideRef } from './bridge/outside-press';
export { usePopover } from './bridge/popover';
export type { PopoverAnchor, PopoverOptions, PopoverPlacement, PopoverHover } from './bridge/popover';
export { usePopupSurface } from './bridge/popup-surface';
export type { PopupSurface, PopupSurfaceOptions, PopupInitialFocus } from './bridge/popup-surface';
export { usePopupTrigger } from './bridge/popup-trigger';
export type { PopupTrigger, PopupKind } from './bridge/popup-trigger';
export { useBarFocus, barFocusAround, asFocusTarget, useBarFocusOfTrigger, isDisplayed } from './bridge/bar-focus';
export { useBarTitleHidden } from './bridge/bar-title';
export type { BarTitle } from './bridge/bar-title';
export { WAY_BACK_ATTR, wayBackProps } from './bridge/way-back';
export { ChoiceReplacesSelector, useChoiceReplacesSelector } from './bridge/choice-replaces-selector';
export { DisplayClassProvider, useDisplayClass } from './bridge/display-class';
export type { DisplayClass } from './bridge/display-class';
export { useTouchOnly } from './bridge/touch-only';
export { SurfaceProvider, useSurface, cardSurfaceClass, insetClass, paintedLevel, panelSurface } from './bridge/surface';
export type { Surface, SurfaceLevel, InsetKind, InsetSize } from './bridge/surface';
export { separatorMove, separatorStep, movedSize } from './bridge/separator';
export type { SeparatorMove, SeparatorOrientation } from './bridge/separator';
// A popover surface needs both its own ref and the hook's setFloating on one element; controls
// must not import floating-ui themselves (it would bundle a second React), so the merge comes from here.
export { useMergeRefs } from '@floating-ui/react';
export { useListReorder, reorderState } from './bridge/list-reorder';
export type {
  ListReorder,
  ListReorderOptions,
  ReorderAxis,
  ReorderContainerProps,
  ReorderDirection,
  ReorderDropTarget,
  ReorderHandleProps,
  ReorderItemProps,
  ReorderItemState,
  ReorderSide,
  ReorderStep,
  ReorderZoneProps,
} from './bridge/list-reorder';
export type { TLCellProps } from './bridge/types';
export { useImageSrc } from './bridge/image-source';
export { useUpload } from './bridge/upload';
export { filesFormData } from './bridge/upload-request';
export type { UploadState, UploadPart } from './bridge/upload';
export { downloadBlob } from './bridge/download-blob';
export type { DownloadFailure } from './bridge/download-blob';
export { avatarInitials } from './bridge/avatar';
export { categoryOf } from './bridge/category';
export { textOn } from './bridge/text-on';
// The state contract of the replaceable components, generated from state.proto: one message per
// component (e.g. ButtonStateJson for TLButton), read with useTLState<Partial<ButtonStateJson>>().
export type {
  ControlStateJson,
  FieldStateJson,
  TypingFieldStateJson,
  ChildControlJson,
  BadgeJson,
  FileChooserJson,
  ButtonStateJson,
  ToggleButtonStateJson,
  CheckboxStateJson,
  TextInputStateJson,
  SuggestionEntryJson,
  PasswordInputStateJson,
  NumberInputStateJson,
  DatePickerStateJson,
  UtcOffsetJson,
  SelectStateJson,
  DropdownSelectStateJson,
  TabBarStateJson,
  AccordionStateJson,
  WindowStateJson,
  DialogStateJson,
  PopoverStateJson,
  MenuStateJson,
  SnackbarStateJson,
  AlertStateJson,
  FormFieldStateJson,
  TextStateJson,
  LinkStateJson,
  AppBarStateJson,
  BreadcrumbStateJson,
  ProgressStateJson,
  DividerStateJson,
  ImageSourceStateJson,
  AvatarStateJson,
  SliderStateJson,
  FloatingActionStateJson,
  DataListStateJson,
  SideRailStateJson,
  SideRailSectionsStateJson,
} from './state/control-state';
export { useI18N } from './bridge/i18n';
export { useCopyToClipboard, COPIED_DISPLAY_MS } from './bridge/clipboard';
export type { CopyToClipboard, CopyOutcome } from './bridge/clipboard';
export { scrollToAnchor, scrollingAncestor, scrollBox, isOverflowHidden, revealInBox } from './bridge/scroll';
export { KEYBOARD_ENTRY_ATTR, keyboardEntryProps, keyboardEntry } from './bridge/keyboard-entry';
export { resolveAddress, isScriptAddress, opensPage, LINK_REL, LINK_TARGET } from './bridge/address';
export { useSystemPrefersDark } from './bridge/system-appearance';
export { lockMode, THEME_CLIENT_API, LOCK_MODE_FUNCTION } from './bridge/theme-mode';
export type { ThemeMode } from './bridge/theme-mode';
export { rootClassName, stateAttr } from './bridge/css';
export { tokenPx, tokenMs, useTokenPx, useTokenSwitch } from './bridge/token-px';
export { useElementMeasurement, useElementWidth, useElementHeight, useColumnWidth, useScrollsVertically } from './bridge/element-size';
export { isEditorTarget } from './bridge/editor-target';
export { filterOptions, labelMatches } from './bridge/filter-options';
export { useListMarking, markGestureOf } from './bridge/list-marking';
export type { ListMarking, MarkGesture } from './bridge/list-marking';
export { isListCursorKey, moveListCursor, listPageSize, usePointerMoved } from './bridge/list-cursor';
export type { ListCursorKey } from './bridge/list-cursor';
export { useFocusAfterRemove, focusIfLost, focusIfLostAfterUpdate } from './bridge/focus-after-remove';
export type { FocusAfterRemove } from './bridge/focus-after-remove';
export {
  contentFocusTarget, sectionFocusTarget, isOperable, useEntryFocus, useNotedFocus,
} from './bridge/entry-focus';
export * from './bridge/icons';
export { useKeyedTransition, TRANSITION_FALLBACK_MS } from './bridge/transition';
export type { KeyedTransitionOptions } from './bridge/transition';
export { FILL_CLASS, useFill, useFillHost, FillProvider, FillBarrier, FillGate, FlowRegion, useFlowRegion, useFlowHeight } from './bridge/fill';
export type { FillHost } from './bridge/fill';
export { default as TLChild } from './bridge/TLChild';
export { ThemeIcon } from './bridge/ThemeIcon';
export { VisibleText, markInvisibleText, unmarkedText, visiblePieces, visibleString } from './bridge/visible-text';
export { getContextPath } from './bridge/page-context';
export type { TextPiece } from './bridge/visible-text';
export type { ChildDescriptor } from './bridge/TLChild';
export { useChildContexts, useChildStates, useChildCommand } from './bridge/child-states';
export { useFloatingFrame, FloatingFrame, FloatingRail, useFloatingAnchor, FLOATING_RAIL_CLASS } from './bridge/floating-anchor';
export type { FloatingEdge, FloatingFrameHost, FloatingAnchor } from './bridge/floating-anchor';
export { useHeadBar, HeadBar, HeadOffer, useOfferedHead, useHeadTitle, HeadPart, HeadName, headBarOf, HEAD_BAR_CLASS } from './bridge/head-bar';
export type { Head, HeadPlace, HeadBarHost, HeadBarProps } from './bridge/head-bar';
export { registerTransientOverlay, useTransientOverlay, useTransientOverlayRects, clearance, useOverlayClearance } from './bridge/transient-overlay';
export type { ClearanceBox } from './bridge/transient-overlay';
export { wallClock } from './bridge/wall-clock';
export { useDisplayTime, RELEASE_GRACE_MS } from './bridge/display-time';
export type { DisplayTime, HoldProps } from './bridge/display-time';

// Re-export React so that control bundles use the SAME React instance.
//
// IMPORTANT: Controls in tl-react-controls.js MUST import React from 'tl-react-bridge',
// NOT from 'react' directly.  Importing from 'react' bundles a second copy of React into
// the controls bundle, which causes "useState is null" errors at runtime because hooks
// only work when called against the same React instance that rendered the component tree.
//
// Correct:   import { React, useTLState } from 'tl-react-bridge';
// WRONG:     import React, { useState } from 'react';   // <-- duplicates React!
import React from 'react';
import ReactDOM from 'react-dom';
export { React, ReactDOM };

// Re-export the react-dom entry points that controls legitimately need. Without these, a control
// has no rule-conforming way to create a portal and is forced to `import { createPortal } from
// 'react-dom'` -- which drags a second copy of React *and* react-dom into tl-react-controls.js,
// exactly what the note above forbids.
export const createPortal = ReactDOM.createPortal;
export const flushSync = ReactDOM.flushSync;

// Re-export the automatic JSX runtime of the same React instance. A module that bundles a library
// compiled with the automatic runtime (e.g. Material UI, whose prebuilt code calls
// `jsx(type, props, key)` from 'react/jsx-runtime') aliases 'react/jsx-runtime' to a shim
// re-exporting these:
//
//   export { jsx, jsxs, Fragment } from 'tl-react-bridge';
//
// `React.createElement` is no substitute: it reads its third argument as children, so a keyed
// `jsx` call would replace the children passed in the props.
export { jsx, jsxs, Fragment } from 'react/jsx-runtime';

// Expose bridge functions on window so that server-generated inline scripts
// (e.g. TLReact.mount(...) from ReactControl), FunctionCall events of the server
// (e.g. TLReact.webAuthnSignal(...) from ReactWebAuthnControl), GWT-compiled code
// (e.g. ReactBridge.subscribe()) and a page hosting React controls among its own
// (TLReact.dispatchKeydown(...) from a classic page's host script) can call them.
import { mount, mountField, discoverAndMount } from './bridge/tl-react-bridge';
import { subscribe as sseSubscribe, unsubscribe as sseUnsubscribe } from './bridge/sse-client';
import { scrollToAnchor } from './bridge/scroll';
import { webAuthnSignal } from './bridge/webauthn-signals';
import { dispatchKeydown } from './bridge/keyboard-dispatcher';
(window as any).TLReact = {
  mount, mountField, discoverAndMount, subscribe: sseSubscribe, unsubscribe: sseUnsubscribe, scrollToAnchor,
  webAuthnSignal, dispatchKeydown,
};

// Initialize window self-close notification for multi-window support.
import { initSelfCloseNotification } from './bridge/window-manager';
initSelfCloseNotification();

// Initialize client-side route synchronization (pushState/popstate handling).
import { initRouteSync } from './bridge/route-sync';
initRouteSync();

// Mark the root of the page with the display class of the window (compact or regular), for the style sheets.
import { initDisplayClassMark } from './bridge/display-class';
initDisplayClassMark();

// Report the display class of the window to the server.
import { initDisplayClassReport } from './bridge/display-class-report';
initDisplayClassReport();

// Initialize per-window tooltip host (delegate handler + popover portal root).
import { initTooltipHost } from './bridge/tooltip-host';
if (document.readyState === 'loading') {
  window.addEventListener('DOMContentLoaded', () => initTooltipHost(), { once: true });
} else {
  initTooltipHost();
}

// Initialize the busy overlay locking the page while commands take longer than the page's delay.
import { initBusyOverlay } from './bridge/busy-overlay';
if (document.readyState === 'loading') {
  window.addEventListener('DOMContentLoaded', () => initBusyOverlay(), { once: true });
} else {
  initBusyOverlay();
}

// Install the single document-level keyboard-gesture dispatcher.
import { initKeyboardDispatcher } from './bridge/keyboard-dispatcher';
initKeyboardDispatcher();

// Initialize the overview of the keyboard shortcuts, opened by `?` and from the user menu.
import { initShortcutsOverview } from './bridge/shortcuts-overview';
if (document.readyState === 'loading') {
  window.addEventListener('DOMContentLoaded', () => initShortcutsOverview(), { once: true });
} else {
  initShortcutsOverview();
}

// Initialize the "select view" picker (cross-window pick mode for the View Designer).
import { initElementPicker } from './bridge/element-picker';
initElementPicker();

// Install the single document-level focus-trap listener (confines focus to modal surfaces).
import { initFocusTrap } from './bridge/focus-trap';
initFocusTrap();

// Install the document listener that marks the start of a press gesture, ahead of the listeners
// with which the open surfaces close themselves on an outside press.
import { initOutsidePress } from './bridge/outside-press';
initOutsidePress();
export {
  useTableViewPreferences,
  resetTableViewPreferencesForTest,
} from './bridge/table-view-preferences';
export type { TableViewPreferences } from './bridge/table-view-preferences';
