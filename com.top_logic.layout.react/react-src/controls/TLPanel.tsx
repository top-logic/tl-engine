import {
  React, useTLState, useTLCommand, TLChild, useI18N, useFillHost, FillProvider, FillBarrier, FlowRegion, useFlowRegion,
  rootClassName, stateAttr,
  ThemeIcon, ButtonDefaults, ToolbarKeepsLabels, useStandaloneKeyboardScope, usePart, SurfaceProvider, useSurface, panelSurface,
  isInteractiveWithin, useFloatingFrame, FloatingFrame, FloatingRail, FieldExplanation, explanationTooltip, tooltipProps,
  useDisplayClass, useFileDrop, WHOLE_CONTROL,
  useBarFocus, useOfferedHead, useHeadTitle, HeadOffer, HeadPart, HeadName,
} from 'tl-react-bridge';
import type { TLCellProps, Surface } from 'tl-react-bridge';

const { useCallback, useMemo, useState } = React;

const I18N_KEYS = {
  'js.panel.minimize': 'Minimize',
  'js.panel.maximize': 'Maximize',
  'js.panel.restore': 'Restore',
  'js.panel.popOut': 'Open in a window of its own',
  'js.panel.dock': 'Bring back to the main window',
};

/** Icon of the button minimizing the panel. */
const MINIMIZE_ICON = 'css:fa-solid fa-window-minimize';

/** Icon of the button maximizing the panel. */
const MAXIMIZE_ICON = 'css:fa-solid fa-window-maximize';

/** Icon of the button restoring a minimized or maximized panel. */
const RESTORE_ICON = 'css:fa-solid fa-window-restore';

/** Icon of the button opening the panel in a window of its own. */
const POP_OUT_ICON = 'css:fa-solid fa-arrow-up-right-from-square';

/** Icon of the button bringing the panel back from its window to the main window. */
const DOCK_ICON = 'css:fa-solid fa-arrow-right-to-bracket';

/**
 * Whether a pointer gesture on the head of a panel is the head's: not on a button or another interactive element of
 * the head, and not anywhere in the slot of the header content or of the toolbar - its empty space included (spec §3:
 * clicks on the toolbar stay its own). React events bubble through portals: a gesture whose target lies outside the
 * head's DOM - a menu of the toolbar, opened on the page - is never the head's.
 */
function ownedByHead(event: React.MouseEvent<HTMLElement>): boolean {
  return event.target instanceof Node && event.currentTarget.contains(event.target)
    && !isInteractiveWithin(event.target, event.currentTarget)
    && !(event.target instanceof Element && event.target.closest('.tl-titlebar__trailing, .tl-titlebar__actions'));
}

/**
 * A panel with a titled toolbar header wrapping a single child content area.
 *
 * State:
 * - title: string
 * - explanation: string (what the panel shows, may be absent: the tooltip of the title; a panel without title shows
 *     it through an info icon in its head before the toolbar, or beside its content when it has no head)
 * - explanationHelp: boolean (the explanation is offered as help text as well, e.g. in edit mode: an icon beside the
 *     title - or the info icon - shows and hides it below the head)
 * - titleContent: ChildDescriptor (rendered in the title area, may be absent)
 * - headerContent: ChildDescriptor (rendered at the end of the head before the toolbar, may be absent; a click on it is
 *     its own, and hoverActions leaves it visible)
 * - expansionState: "NORMALIZED" | "MINIMIZED" | "MAXIMIZED" | "HIDDEN"
 * - showMinimize: boolean
 * - showMaximize: boolean (not offered in the compact display class, where the panel fills the screen anyway)
 * - showPopOut: boolean (opens the panel in a browser window of its own; not offered in the compact display class, nor
 *     while the panel is minimized)
 * - showDock: boolean (brings the panel back from the browser window of its own it is shown in)
 * - fill: boolean (absent: the panel fills while its content fills, e.g. a table; true: fills even
 *     around content of its own size; false: does not pass the fill request of its content on to
 *     its container)
 * - width: string (a CSS width of the panel's own, e.g. "380px", instead of the width its
 *     container offers; capped at the available width, so the panel stays visible on a narrow
 *     screen)
 * - hoverActions: boolean (hide toolbar buttons until the panel is hovered or a button is focused)
 * - appearance: "default" | "card" | "elevated-card" (card draws the panel with the part Card,
 *     elevated-card as an elevated one, which only a design with a shadow for cards draws differently)
 * - toolbar: ChildDescriptor (a TLToolbar control, may be absent)
 * - buttonBar: ChildDescriptor (a TLToolbar control, may be absent)
 * - child: ChildDescriptor (absent while the panel is shown in a browser window of its own)
 * - errorMessage: string (validation error displayed below the content, may be absent)
 * - errorIcon: string (encoded theme icon displayed in front of the error message)
 *
 * - fileDrops, fileDropVerdicts: files dragged from outside the browser that can be dropped anywhere on the panel,
 *     see useFileDrop
 *
 * The panel is a frame for floating elements (useFloatingFrame): an element floating in its content - a floating
 * action button - is placed against the edges of its body and stays there while the body scrolls.
 *
 * Directly below a head that is offered to it (see useHeadBar) - the bar above the detail on a phone, the head of the
 * chat dock - the panel puts its own head into that one: title with explanation, free content, toolbar and buttons. It
 * offers no minimizing there, since it is what the screen shows. A panel drawn as a card or with a width of its own does
 * not adjoin the head over the full width and keeps its head, and so does a minimized one, whose head is all there is of
 * it, and a maximized one, which covers the head. A panel without a head of its own passes the offer on to its content.
 *
 * Handles like a window: a double click on the head maximizes and restores, Escape restores a maximized panel (through
 * the keyboard dispatcher, so a popup inside it closes first), a click anywhere on the head of a minimized panel opens
 * it. The buttons stay the way for the keyboard.
 */
const TLPanel: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const surface = useSurface();
  const barFocus = useBarFocus(controlId);

  const title = state.title as string;
  const expansionState = (state.expansionState as string) ?? 'NORMALIZED';
  const showMinimize = state.showMinimize === true;
  const isMaximized = expansionState === 'MAXIMIZED';
  // On a small screen the panel fills the screen anyway: it offers to maximize only on a regular one, and to restore
  // while it is maximized.
  const compact = useDisplayClass() === 'compact';
  const showMaximize = state.showMaximize === true && (!compact || isMaximized);
  const showDock = state.showDock === true;
  const fullLine = state.fullLine === true;
  const alwaysFill = state.fill === true;
  const neverFill = state.fill === false;
  const hoverActions = state.hoverActions === true;
  const appearance = state.appearance as string | undefined;
  const card = appearance === 'card' || appearance === 'elevated-card';
  const width = (state.width as string | undefined) ?? undefined;
  const errorMessage = state.errorMessage as string | undefined;
  const explanation = (state.explanation as string | undefined) ?? null;
  const explanationHelp = state.explanationHelp === true && !!explanation;
  const [helpVisible, setHelpVisible] = useState(false);
  const toggleHelp = useCallback(() => setHelpVisible(shown => !shown), []);

  const isMinimized = expansionState === 'MINIMIZED';
  const isHidden = expansionState === 'HIDDEN';
  // A window of its own on a small screen would cover the application: the panel offers it only on a regular one.
  const showPopOut = state.showPopOut === true && !compact && !isMinimized;
  // Hidden by the server (ControlState.hidden): the panel is styled away and keeps its content mounted with its local
  // state, so that showing it again restores it as it was.
  const styledAway = state.hidden === true;
  const bodyId = `${controlId}-body`;
  const helpId = `${controlId}-help`;

  // What the panel is for the components inside: drawn as a card it is a surface and raises the level, plain it
  // paints none and passes on the level it lies on.
  const inner = useMemo<Surface>(() => panelSurface(surface, card), [surface, card]);

  const handleMinimize = useCallback(() => {
    sendCommand('toggleMinimize');
  }, [sendCommand]);

  const handleMaximize = useCallback(() => {
    sendCommand('toggleMaximize');
  }, [sendCommand]);

  // The window opens as large as the panel is displayed.
  const handlePopOut = useCallback(() => {
    const rect = document.getElementById(controlId)?.getBoundingClientRect();
    sendCommand('popOut', rect ? { width: Math.round(rect.width), height: Math.round(rect.height) } : {});
  }, [sendCommand, controlId]);

  const handleDock = useCallback(() => {
    sendCommand('dock');
  }, [sendCommand]);

  // The head as a window's: a double click maximizes or restores, a click opens a minimized panel (ownedByHead).
  const handleHeadDoubleClick = useCallback((event: React.MouseEvent<HTMLElement>) => {
    if (!showMaximize || isMinimized || !ownedByHead(event)) {
      return;
    }
    handleMaximize();
  }, [showMaximize, isMinimized, handleMaximize]);

  const handleHeadClick = useCallback((event: React.MouseEvent<HTMLElement>) => {
    if (!showMinimize || !isMinimized || !ownedByHead(event)) {
      return;
    }
    handleMinimize();
  }, [showMinimize, isMinimized, handleMinimize]);

  // Escape restores a maximized panel. It goes through the keyboard dispatcher, not through this panel's own key
  // handler: the newest scope wins, so a popup opened inside the maximized panel closes first, and the dispatcher
  // stands down for an Escape an inner element has used already.
  useStandaloneKeyboardScope(isMaximized, { ESCAPE: handleMaximize });

  // The panel takes part in the fill contract as a container: it fills while it is configured to,
  // or while its content fills - a table, a split - which can only resolve its height against a
  // body of definite height. A hidden panel renders no content or is styled away and occupies no
  // space, so it asks its container for none either. A panel configured not to fill ends the chain at its body
  // instead: the request of its content reaches no container.
  const [fillClass, fillHost] = useFillHost(alwaysFill && !isHidden && !styledAway);
  // The body stands in the flow region the panel stands in (see FlowRegion), its barrier included: in the scrolling
  // column the panel is as high as its content, so its body bounds nothing. Maximized, the panel covers its maximize
  // root and its body is a bounded region again.
  const bodyFlowing = useFlowRegion() && !isMaximized;
  const floating = useFloatingFrame();
  const Button = usePart('Button');
  const Card = usePart('Card');
  // Minimized, the head is the target; maximized, the panel as it covers its container.
  const fileDrop = useFileDrop(WHOLE_CONTROL);

  // The head of the panel, on it or in the one offered to it.
  const hasTitle = !!title && title.trim() !== '';
  const offered = useOfferedHead(controlId);
  const adjoinsHead = offered !== null && !card && !width && !isMinimized && !isMaximized && !isHidden && !styledAway;
  const hasContentHead = hasTitle || !!state.titleContent || !!state.headerContent || !!state.toolbar || showDock;
  const outerHead = adjoinsHead && hasContentHead ? offered : null;
  useHeadTitle(outerHead, hasTitle || !!state.titleContent);

  if (isHidden) {
    return null;
  }

  // The height comes from the container: a bounded region (a split pane, a tab content) stretches the panel to its
  // own height, a column (a stack) leaves it the height of its content unless it fills. Maximized, the design system
  // places the panel over its container.
  const panelStyle: React.CSSProperties | undefined = styledAway
    ? { display: 'none' }
    : isMaximized
      ? undefined
      : { width: width ?? '100%', ...(width ? { maxWidth: '100%' } : {}) };

  // Render the head only when it carries something: a title, free content, a toolbar, or a button. A chrome-less panel (a fill
  // panel whose tab already labels it) then shows just its content.
  const offersMinimize = showMinimize && !isMaximized && !adjoinsHead;
  const hasButtons = offersMinimize || (showMaximize && !isMinimized) || showPopOut || showDock;
  const hasHeader = hasTitle || !!state.titleContent || !!state.headerContent || !!state.toolbar || hasButtons;

  // The explanation stands at the title. Without title, an info icon carries it: in the head beside the toolbar and
  // the buttons, where the panel has a head, otherwise beside the content. The row around the content and the icon
  // (explained) is there in both cases: a head appearing or going - with the first command of an edited content - moves
  // the icon only, and the content stays mounted.
  const explanationDeclaration = explanationTooltip(false, explanation);
  const headInfo = !hasTitle && hasHeader && explanationDeclaration !== null;
  const explained = !hasTitle && explanationDeclaration !== null;
  const explanationIcon = (className: string) => explanationDeclaration !== null && (
    <FieldExplanation tooltip={explanationDeclaration} className={className}
      helpId={explanationHelp ? helpId : undefined} helpVisible={helpVisible} onToggleHelp={toggleHelp} />
  );

  const childId = (state.child as { controlId?: string } | null | undefined)?.controlId ?? '';
  const body = (
    <div id={bodyId} className="tl-panel__body">
      <SurfaceProvider value={inner}>
        <HeadOffer head={adjoinsHead && !hasContentHead ? offered : null} to={childId}>
          <FloatingFrame host={floating}>
            {neverFill ? (
              <FillBarrier>
                <FlowRegion flowing={bodyFlowing}>
                  {state.child != null && <TLChild control={state.child} />}
                </FlowRegion>
              </FillBarrier>
            ) : (
              <FillProvider host={fillHost}>
                <FlowRegion flowing={bodyFlowing}>
                  {state.child != null && <TLChild control={state.child} />}
                </FlowRegion>
              </FillProvider>
            )}
          </FloatingFrame>
        </HeadOffer>
      </SurfaceProvider>
    </div>
  );

  const minimizeLabel = isMinimized ? i18n['js.panel.restore'] : i18n['js.panel.minimize'];
  const maximizeLabel = isMaximized ? i18n['js.panel.restore'] : i18n['js.panel.maximize'];

  const headExplanation = ((hasTitle && explanationHelp) || headInfo) ? explanationIcon('tl-titlebar__help') : null;
  const titleContent = state.titleContent ? <TLChild control={state.titleContent} /> : null;
  const trailing = state.headerContent ? (
    <ButtonDefaults appearance="ghost" small>
      <TLChild control={state.headerContent} />
    </ButtonDefaults>
  ) : null;
  const buttons = (className: string) => hasButtons && (
    <div className={className}>
      {offersMinimize && (
        <Button
          label={minimizeLabel}
          image={isMinimized ? RESTORE_ICON : MINIMIZE_ICON}
          display="icon-only"
          appearance="ghost"
          small
          aria-expanded={!isMinimized}
          aria-controls={isMinimized ? undefined : bodyId}
          onClick={handleMinimize}
        />
      )}
      {showMaximize && !isMinimized && (
        <Button
          label={maximizeLabel}
          image={isMaximized ? RESTORE_ICON : MAXIMIZE_ICON}
          display="icon-only"
          appearance="ghost"
          small
          onClick={handleMaximize}
        />
      )}
      {showPopOut && (
        <Button
          label={i18n['js.panel.popOut']}
          image={POP_OUT_ICON}
          display="icon-only"
          appearance="ghost"
          small
          onClick={handlePopOut}
        />
      )}
      {showDock && (
        <Button
          label={i18n['js.panel.dock']}
          image={DOCK_ICON}
          display="icon-only"
          appearance="ghost"
          small
          onClick={handleDock}
        />
      )}
    </div>
  );

  // The parts of the head stand in the offered head, the content of the panel stays where it is.
  const ownHead = outerHead ? (
    <>
      <HeadPart head={outerHead} place="title">
        {hasTitle && <HeadName {...tooltipProps(explanation)}>{title}</HeadName>}
        {headExplanation && <span className="tl-head-bar__fixed">{headExplanation}</span>}
        {titleContent && <div className="tl-head-bar__content">{titleContent}</div>}
      </HeadPart>
      <HeadPart head={outerHead} place="end">
        {trailing && <div className="tl-head-bar__fixed">{trailing}</div>}
        {!!state.toolbar && (
          <div className="tl-head-bar__actions">
            <TLChild control={state.toolbar} />
          </div>
        )}
        {buttons('tl-head-bar__fixed')}
      </HeadPart>
    </>
  ) : hasHeader && (
    <div ref={barFocus} className="tl-titlebar" onDoubleClick={handleHeadDoubleClick} onClick={handleHeadClick}>
      {hasTitle && <h2 className="tl-titlebar__title tl-type-heading-sm" {...tooltipProps(explanation)}>{title}</h2>}
      {headExplanation && <span className="tl-titlebar__explanation">{headExplanation}</span>}
      {titleContent && <div className="tl-titlebar__content">{titleContent}</div>}
      {trailing && <div className="tl-titlebar__trailing">{trailing}</div>}
      {!!state.toolbar && (
        <div className="tl-titlebar__actions">
          <TLChild control={state.toolbar} />
        </div>
      )}
      {buttons('tl-titlebar__buttons')}
    </div>
  );

  const className = rootClassName(state, 'tl-panel', fullLine && 'tl-panel--full-line',
    hoverActions && 'tl-panel--hover-actions', fillClass);
  const stateWords = stateAttr(isMinimized && 'minimized', isMaximized && 'maximized', fileDrop.rootState);

  const content = (
    <>
      {fileDrop.overlay}
      {ownHead}
      {!isMinimized && explanationHelp && (
        <div id={helpId} className="tl-panel__help-text tl-type-label" hidden={!helpVisible}>{explanation}</div>
      )}
      {!isMinimized && <FloatingRail host={floating} edge="top" />}
      {!isMinimized && (explained ? (
        <div className="tl-panel__explained">
          {body}
          {!headInfo && <span className="tl-panel__info">{explanationIcon('tl-panel__help')}</span>}
        </div>
      ) : body)}
      {!isMinimized && <FloatingRail host={floating} edge="bottom" />}
      {!isMinimized && errorMessage && (
        <div className="tl-form-field__message tl-type-label" role="alert">
          {typeof state.errorIcon === 'string' && <ThemeIcon encoded={state.errorIcon} className="tl-icon-sm" />}
          <span>{errorMessage}</span>
        </div>
      )}
      {!isMinimized && !!state.buttonBar && (
        <ButtonDefaults appearance="secondary">
          <ToolbarKeepsLabels.Provider value>
            <div ref={barFocus} className="tl-button-bar">
              <TLChild control={state.buttonBar} />
            </div>
          </ToolbarKeepsLabels.Provider>
        </ButtonDefaults>
      )}
    </>
  );

  // Drawn as a card, the root of the panel is the part Card. The root stays the same component in every state of the
  // panel, so its content stays mounted.
  return card ? (
    <Card id={controlId} level={surface.level} elevated={appearance === 'elevated-card'} className={className}
      data-tl-state={stateWords} aria-busy={fileDrop.busy || undefined} style={panelStyle}
      onDragOver={fileDrop.onDragOver} onDragLeave={fileDrop.onDragLeave} onDrop={fileDrop.onDrop}>
      {content}
    </Card>
  ) : (
    <div id={controlId} className={className} data-tl-state={stateWords} aria-busy={fileDrop.busy || undefined}
      style={panelStyle} onDragOver={fileDrop.onDragOver} onDragLeave={fileDrop.onDragLeave} onDrop={fileDrop.onDrop}>
      {content}
    </div>
  );
};

export default TLPanel;
