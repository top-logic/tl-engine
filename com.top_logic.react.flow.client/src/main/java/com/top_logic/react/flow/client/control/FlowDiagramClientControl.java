/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.client.control;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.vectomatic.dom.svg.OMNode;
import org.vectomatic.dom.svg.OMSVGDocument;
import org.vectomatic.dom.svg.OMSVGElement;
import org.vectomatic.dom.svg.OMSVGMatrix;
import org.vectomatic.dom.svg.OMSVGRect;
import org.vectomatic.dom.svg.OMSVGSVGElement;
import org.vectomatic.dom.svg.impl.SVGGElement;
import org.vectomatic.dom.svg.utils.OMSVGParser;

import com.google.gwt.core.client.JavaScriptObject;
import com.google.gwt.user.client.Timer;
import com.top_logic.react.flow.callback.DiagramContext;
import com.top_logic.react.flow.client.bridge.CommandSender;
import com.top_logic.react.flow.client.bridge.ReactBridge;
import com.top_logic.react.flow.client.bridge.StateListener;
import com.top_logic.react.flow.control.DiagramScope;
import com.top_logic.react.flow.control.FlowControlCommon;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.DropRegion;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.operations.DiagramChanges;
import com.top_logic.react.flow.operations.DiagramOperations;
import com.top_logic.react.flow.operations.DiagramView;
import com.top_logic.react.flow.operations.DiagramView.Section;
import com.top_logic.react.flow.operations.SelectableBoxOperations;
import com.top_logic.react.flow.operations.SelectionUtil;
import com.top_logic.react.flow.operations.layout.GanttLayoutOperations;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.model.Drawable;
import com.top_logic.react.flow.svg.MeasuredTexts;
import com.top_logic.react.flow.svg.SvgWriter;

import de.haumacher.msgbuf.graph.SharedGraphNode;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.observer.Observable;
import elemental2.core.JsArray;
import elemental2.core.JsMath;
import elemental2.core.JsNumber;
import elemental2.dom.CSSStyleDeclaration;
import elemental2.dom.DomGlobal;
import elemental2.dom.DragEvent;
import elemental2.dom.Element;
import elemental2.dom.Event;
import elemental2.dom.EventListener;
import elemental2.dom.FontFaceSet;
import elemental2.dom.HTMLDivElement;
import elemental2.dom.HTMLElement;
import elemental2.dom.Image;
import elemental2.dom.KeyboardEvent;
import elemental2.dom.MouseEvent;
import elemental2.dom.NodeList;
import elemental2.dom.PointerEvent;
import elemental2.dom.ResizeObserver;
import elemental2.dom.ResizeObserverCallback;
import elemental2.dom.ResizeObserverEntry;
import elemental2.dom.ViewCSS;
import elemental2.dom.WheelEvent;
import jsinterop.annotations.JsMethod;
import jsinterop.annotations.JsType;
import jsinterop.base.Js;

/**
 * Client-side control for rendering flow diagrams in the React framework.
 *
 * <p>
 * Unlike the legacy {@code JSDiagramControl} which extends {@code AbstractJSControl} and uses AJAX
 * for communication, this control is a standalone class that:
 * </p>
 * <ul>
 * <li>Is mounted from a global JS function ({@code GWT_FlowDiagram.mount(...)})</li>
 * <li>Receives server updates via {@link ReactBridge#subscribe(String, StateListener)}</li>
 * <li>Sends commands to server via the {@link CommandSender} of the React component mounting it</li>
 * </ul>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@JsType
public class FlowDiagramClientControl implements DiagramContext {

	private static final int DEBOUNCE_DELAY_MS = 150;

	/**
	 * Distance in screen pixels the mouse must move with the button pressed until the press
	 * becomes a drag gesture (moving or resizing an element, panning a viewport, drawing a
	 * selection rectangle).
	 *
	 * <p>
	 * A press released before is a click and is left to the click handlers of the diagram
	 * elements.
	 * </p>
	 */
	static final double DRAG_THRESHOLD = 4.0;

	/** CSS class marking the element an open context menu belongs to (tl-react-flow.css). */
	private static final String MENU_TARGET_CSS_CLASS = "tl-flow-menu-target";

	/** DOM event fired when the pointer enters an element or one of its descendants. */
	private static final String POINTER_OVER_EVENT = "pointerover";

	/** DOM event fired when the pointer leaves an element and all of its descendants. */
	private static final String POINTER_LEAVE_EVENT = "pointerleave";

	/** DOM event fired when a mouse button is pressed. */
	private static final String MOUSE_DOWN_EVENT = "mousedown";

	/** DOM event fired when the user requests a context menu. */
	private static final String CONTEXT_MENU_EVENT = "contextmenu";

	/** Selector of the group around the box of an item. */
	private static final String ITEM_SELECTOR = "[" + GanttLayoutOperations.ITEM_ID_ATTR + "]";

	/** Selector of an edge between items. */
	private static final String EDGE_SELECTOR = "." + GanttLayoutOperations.EDGE_CSS_CLASS;

	/** Selector of a selected element. */
	private static final String SELECTED_SELECTOR = "." + SelectableBoxOperations.TL_SELECTED;

	/** State key the server sends the serialized diagram with. */
	private static final String DIAGRAM_STATE = "diagram";

	/** State key the server sends a patch of its changes to the displayed diagram with. */
	private static final String DIAGRAM_PATCH_STATE = "diagramPatch";

	/**
	 * State key the server sends together with the {@link #DIAGRAM_STATE} to tell whether the
	 * diagram replaces the displayed one in the section shown so far.
	 */
	private static final String KEEP_VIEW_STATE = "keepView";

	/**
	 * Event the browser fires on {@link elemental2.dom.Document#fonts} when the fonts requested so
	 * far have been loaded.
	 */
	private static final String FONTS_LOADING_DONE_EVENT = "loadingdone";

	/** {@link FontFaceSet#getStatus()} when no font is being loaded. */
	private static final String FONTS_STATUS_LOADED = "loaded";

	/** CSS class of the element showing the zoom level while the user zooms. */
	private static final String ZOOM_DISPLAY_CSS_CLASS = "zoomDisplay";

	/** CSS class hiding the {@link #ZOOM_DISPLAY_CSS_CLASS zoom display}. */
	private static final String INVISIBLE_CSS_CLASS = "invisible";

	/**
	 * Entry of the result of {@link #nodeAt(double, double, boolean)} holding the ID of the drop
	 * target under the pointer as a string, {@code null} for the diagram as a whole.
	 */
	private static final String NODE_AT_NODE = "node";

	/**
	 * Entry of the result of {@link #nodeAt(double, double, boolean)} holding the ID of the drop
	 * region with arguments a drop on the diagram as a whole is made on, as a string; absent without
	 * such a region.
	 */
	private static final String NODE_AT_REGION = "region";

	/**
	 * Entry of the result of {@link #nodeAt(double, double, boolean)} holding the horizontal
	 * coordinate of the pointer in the coordinate system of the target.
	 */
	private static final String NODE_AT_X = "x";

	/**
	 * Entry of the result of {@link #nodeAt(double, double, boolean)} holding the vertical
	 * coordinate of the pointer in the coordinate system of the target.
	 */
	private static final String NODE_AT_Y = "y";

	/**
	 * Entry of the result of {@link #nodeAt(double, double, boolean)} holding the left edge of the
	 * drop target on the screen, in client coordinates; absent for the diagram as a whole.
	 */
	private static final String NODE_AT_LEFT = "left";

	/** Like {@link #NODE_AT_LEFT}, the top edge. */
	private static final String NODE_AT_TOP = "top";

	/** Like {@link #NODE_AT_LEFT}, the width. */
	private static final String NODE_AT_WIDTH = "width";

	/** Like {@link #NODE_AT_LEFT}, the height. */
	private static final String NODE_AT_HEIGHT = "height";

	/** CSS property whose computed value of the page root is the length of a wheel line step. */
	private static final String FONT_SIZE_PROPERTY = "font-size";

	/**
	 * Length of a wheel line step in pixels, if the font size of the page cannot be determined.
	 */
	private static final double DEFAULT_LINE_HEIGHT = 16;

	private class Scope extends DiagramScope {

		private double _changeTimeout;

		/**
		 * Creates a new Scope.
		 */
		public Scope(int totalParticipants, int participantId) {
			super(totalParticipants, participantId);
			reset();
		}

		@Override
		public void afterChanged(Observable obj, String property) {
			super.afterChanged(obj, property);
			if (_processServerUpdate) {
				_dirtyNodes.add((SharedGraphNode) obj);
				_layoutOutdated |= DiagramChanges.needsLayout(obj, property);
			} else {
				if (_changeTimeout == 0) {
					_changeTimeout =
						DomGlobal.setTimeout(FlowDiagramClientControl.this::onChange, DEBOUNCE_DELAY_MS, this);
				}
			}
		}

		public void reset() {
			_changeTimeout = 0;
		}
	}

	OMSVGDocument _svgDoc;

	private Element _control;

	private OMSVGSVGElement _svg;

	private JSRenderContext _renderContext;

	/**
	 * Measures the text of the diagram through the {@link #_renderContext} and knows whether the
	 * last layout still fits it.
	 */
	private MeasuredTexts _measuredTexts;

	/**
	 * Lays the diagram out again after web fonts have been loaded.
	 *
	 * @see #setupFontLoadListener()
	 */
	private EventListener _fontsLoaded;

	/** Whether a check for loaded fonts is scheduled to run after the current event. */
	private boolean _fontCheckScheduled;

	/**
	 * Whether fonts of the diagram were loaded or the server changed the diagram while a gesture of
	 * the {@link DragHandler} was active, so that the diagram still has to be measured and laid out
	 * again.
	 */
	private boolean _relayoutPending;

	private Scope _scope;

	Diagram _diagram;

	/** The serialization the displayed {@link #_diagram} was read from. */
	private String _diagramJson;

	private final String _controlId;

	/**
	 * The function sending commands to the server, <code>null</code> once the control is
	 * {@link #destroy() destroyed}.
	 */
	private CommandSender _sender;

	final SubIdGenerator _nextId;

	private HTMLDivElement _zoomDisplay;

	private Timer _hideZoomDisplay = null;

	/** The current percentage showing how much the SVG is zoomed in by. */
	int _zoomLevel;

	/** The current size of the control (available space for the SVG). */
	float _controlW, _controlH;

	/** The new size of the control after a resize. */
	float _newCtrlW, _newCtrlH;

	/** The mouse position at which the drag started. */
	double _dragStartX, _dragStartY;

	/** Boolean flag if the user is currently dragging the SVG to pan it. */
	boolean _draggingToPan;

	boolean _resizing;

	/**
	 * Whether the size of the control changed while a drag gesture was active, so that the diagram
	 * still has to be laid out for the size the control has now.
	 */
	private boolean _resizePending;

	private OMSVGRect _viewbox;

	/** Decides which section of the diagram the {@link #_viewbox} shows. */
	private final DiagramView _view = new DiagramView();

	private ResizeObserver _observer;

	/** Flag to indicate that currently a server side triggered diagram update is applied. */
	boolean _processServerUpdate;

	/**
	 * The diagram nodes which are touched during a server side triggered diagram update.
	 *
	 * @see #_processServerUpdate
	 */
	final Set<SharedGraphNode> _dirtyNodes = new HashSet<>();

	/**
	 * Whether a server side triggered diagram update changed something that requires a new layout.
	 *
	 * @see DiagramChanges#needsLayout(Object, String)
	 */
	boolean _layoutOutdated;

	private StateListener _stateListener;

	private DragHandler _dragHandler;

	private SelectionRectangle _selectionRectangle;

	private EventListener _panningSVG;
	private EventListener _startDraggingSVG;
	private EventListener _dropSVG;
	private EventListener _endDraggingSVG;
	private EventListener _zoomOrScrollSVG;
	private EventListener _resetZoom;
	private EventListener _mouseEnter;
	private EventListener _mouseLeave;

	private EventListener _pointerDown;
	private EventListener _pointerMove;
	private EventListener _pointerUp;
	private EventListener _keyDownEsc;

	/**
	 * Keeps the browser from reacting on a mouse button that a click target takes.
	 *
	 * @see DiagramOperations#isButtonTaken(Iterable, MouseButton)
	 */
	private EventListener _buttonDefault;

	/**
	 * Tracks the item under the pointer for {@link #updateEdgeHighlight()}.
	 */
	private EventListener _pointerOverItem;

	/**
	 * Clears the item under the pointer when the pointer leaves the diagram.
	 */
	private EventListener _pointerLeaveDiagram;

	/**
	 * The ID of the item under the pointer (see {@link GanttLayoutOperations#ITEM_ID_ATTR}), or
	 * {@code null}.
	 */
	private String _hoveredItem;

	/**
	 * The ID of the diagram element an open context menu belongs to, or {@code null}.
	 *
	 * @see #setMenuTarget(String)
	 */
	private String _menuTarget;

	/**
	 * Creates a {@link FlowDiagramClientControl}.
	 */
	private FlowDiagramClientControl(String controlId, CommandSender sender) {
		_controlId = controlId;
		_sender = sender;
		_nextId = new SubIdGenerator(controlId);
	}

	/**
	 * Mounts the flow diagram control into the given container element.
	 *
	 * @param container
	 *        The DOM element to render into.
	 * @param controlId
	 *        The server-side control ID.
	 * @param sender
	 *        The function sending the commands of the control to the server.
	 * @param diagramJson
	 *        The diagram model as JSON string.
	 * @return The control instance (exposes {@link #destroy()} to JavaScript).
	 */
	public static FlowDiagramClientControl mount(HTMLDivElement container, String controlId, CommandSender sender,
			String diagramJson) {
		FlowDiagramClientControl instance = new FlowDiagramClientControl(controlId, sender);
		instance.init(container, diagramJson);
		return instance;
	}

	private void init(HTMLDivElement container, String diagramJson) {
		_control = container;
		_renderContext = new JSRenderContext(container);
		_measuredTexts = new MeasuredTexts(_renderContext);

		_svgDoc = OMSVGParser.currentDocument();

		// Create SVG element inside the container.
		String svgId = _controlId + FlowControlCommon.SVG_ID_SUFFIX;
		_svg = _svgDoc.createSVGSVGElement();
		_svg.setId(svgId);
		_svg.setAttribute("width", "100%");
		_svg.setAttribute("height", "100%");
		// Override the grab cursor inherited from draggable="true" on the container.
		_svg.setAttribute("style", "cursor: default");
		_control.appendChild(Js.cast(_svg.getElement()));

		// Enable HTML5 drag events on the container for pan-by-drag.
		((Element) _control).setAttribute("draggable", "true");

		_zoomDisplay = (HTMLDivElement) DomGlobal.document.createElement("div");
		_zoomDisplay.classList.add(ZOOM_DISPLAY_CSS_CLASS, INVISIBLE_CSS_CLASS);
		_control.appendChild(_zoomDisplay);

		_hideZoomDisplay = new Timer() {
			@Override
			public void run() {
				_zoomDisplay.classList.add(INVISIBLE_CSS_CLASS);
			}
		};

		showDiagram(diagramJson, false);

		_draggingToPan = false;

		setupEventListeners();
		setupResizeObserver();
		setupFontLoadListener();
		subscribeToServerUpdates();
	}

	/**
	 * Displays the diagram of the given serialization instead of the one displayed so far.
	 *
	 * <p>
	 * The server replaces the displayed diagram by sending a new serialization in the
	 * {@link #DIAGRAM_STATE} state. The diagram is exchanged in place, so that the patches the
	 * server sends for the new diagram after its serialization are applied to it in the order they
	 * were sent.
	 * </p>
	 *
	 * <p>
	 * When the server asks to keep the view, the section shown so far, its position and scale,
	 * stays as it is, even if the new diagram has no content there, and a selected element outside
	 * of it is not panned into view.
	 * </p>
	 *
	 * @param diagramJson
	 *        The serialized diagram, empty or <code>null</code> to display nothing.
	 * @param keepView
	 *        Whether to show the diagram in the section shown so far instead of choosing the
	 *        section as for a diagram shown the first time, see {@link #KEEP_VIEW_STATE}.
	 */
	private void showDiagram(String diagramJson, boolean keepView) {
		_diagramJson = diagramJson;

		if (_dragHandler != null && _dragHandler.isActive()) {
			_dragHandler.cancel();
		}
		if (_selectionRectangle != null) {
			_selectionRectangle.cancel();
		}
		// The section shown so far, which may differ from the one the server stores: a size
		// change of the control is not sent to the server.
		Section shown = _viewbox == null || _viewbox.getWidth() <= 0 ? null : shownSection();
		boolean keepShown = keepView && shown != null;

		clearSvg();
		_dirtyNodes.clear();
		if (_diagram != null) {
			_diagram.releaseClicks();
		}
		_diagram = null;
		_scope = null;
		_viewbox = null;

		if (diagramJson != null && !diagramJson.isEmpty()) {
			try {
				Scope scope = new Scope(2, 1);
				Diagram diagram = Diagram.readDiagram(scope, new JsonReader(new StringR(diagramJson)));
				diagram.setContext(this);

				// The size the diagram is laid out for and fitted into.
				_controlW = _control.clientWidth;
				_controlH = _control.clientHeight;
				_newCtrlW = _controlW;
				_newCtrlH = _controlH;
				_resizePending = false;

				layoutDiagram(diagram);
				Section section = _view.display(diagram, _controlW, _controlH, shown, keepShown);

				_scope = scope;
				diagram.draw(svgBuilder(), _measuredTexts, null);

				// Drop layout-induced scope changes so they don't trigger an update command.
				_scope.dropChanges();
				_scope.reset();

				_diagram = diagram;

				_viewbox = _svg.getViewBox().getBaseVal();
				show(section);
				calcZoomLevel(false);
				updateEdgeHighlight();
				updateMenuTarget();

				Element selectedPart = _control.querySelector(".tlSelected");
				if (selectedPart != null && !diagram.isFixedView() && !keepShown) {
					panIntoView(selectedPart);
				}
			} catch (IOException ex) {
				DomGlobal.console.error("Failed to parse diagram data: ", ex.getMessage());
			}
		}

		injectDragStyles();
	}

	/**
	 * Lays out the given diagram within the current size of the control at scale 1.
	 *
	 * <p>
	 * A dimension of the control that is not known yet (zero) is offered as unlimited.
	 * </p>
	 */
	private void layoutDiagram(Diagram diagram) {
		_relayoutPending = false;
		_renderContext.updateDefaultFont();
		_measuredTexts.reset();
		diagram.layout(_measuredTexts, availableSpace(_controlW), availableSpace(_controlH));
	}

	private static double availableSpace(double controlSize) {
		return controlSize > 0 ? controlSize : Double.POSITIVE_INFINITY;
	}

	/**
	 * The section of the diagram shown currently.
	 */
	private Section shownSection() {
		return new Section(_viewbox.getX(), _viewbox.getY(), _viewbox.getWidth(), _viewbox.getHeight());
	}

	/**
	 * Shows the given section of the diagram.
	 */
	private void show(Section section) {
		_viewbox.setX((float) section.getX());
		_viewbox.setY((float) section.getY());
		_viewbox.setWidth((float) section.getWidth());
		_viewbox.setHeight((float) section.getHeight());
	}

	/**
	 * Whether the displayed diagram is shown unscaled at its origin, without panning and zooming
	 * of the whole diagram.
	 */
	private boolean isFixedView() {
		return _diagram != null && _diagram.isFixedView();
	}

	/**
	 * Removes everything drawn into the SVG.
	 */
	private void clearSvg() {
		OMNode child = _svg.getFirstChild();
		while (child != null) {
			OMNode next = child.getNextSibling();
			_svg.removeChild(child);
			child = next;
		}
	}

	private void setupEventListeners() {
		_panningSVG = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				if (_draggingToPan) {
					DragEvent event = (DragEvent) evt;

					double dragDeltaX = _dragStartX - event.clientX;
					double dragDeltaY = _dragStartY - event.clientY;

					panSVG(dragDeltaX, dragDeltaY, false);

					_dragStartX = event.clientX;
					_dragStartY = event.clientY;
					event.stopImmediatePropagation();
					event.preventDefault();
				}
			}
		};

		_startDraggingSVG = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				// If our DragHandler or a selection rectangle owns this gesture, suppress the native
				// drag (pan). A fixed view is not panned at all.
				if (isFixedView()
					|| (_dragHandler != null && _dragHandler.isActive())
					|| (_selectionRectangle != null && _selectionRectangle.isStarted())) {
					evt.preventDefault();
					return;
				}

				DragEvent event = (DragEvent) evt;
				_dragStartX = event.clientX;
				_dragStartY = event.clientY;

				Image img = (Image) DomGlobal.document.createElement("img");
				img.src = "data:image/gif;base64,R0lGODlhAQABAIAAAAUEBAAAACwAAAAAAQABAAACAkQBADs=";
				event.dataTransfer.setDragImage(img, 0, 0);

				_draggingToPan = true;

				DomGlobal.window.addEventListener("dragover", _panningSVG);

				event.stopImmediatePropagation();
			}
		};

		_dropSVG = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				// Only the end of a pan is handled here; a drop of objects dragged onto the diagram
				// is left to the drop handling of the view layer.
				if (!_draggingToPan) {
					return;
				}
				DragEvent event = (DragEvent) evt;

				event.stopImmediatePropagation();
				event.preventDefault();
			}
		};

		_endDraggingSVG = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				DragEvent event = (DragEvent) evt;

				_draggingToPan = false;

				DomGlobal.window.removeEventListener("dragover", _panningSVG);

				event.stopImmediatePropagation();
			}
		};

		_zoomOrScrollSVG = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				WheelEvent event = (WheelEvent) evt;
				if (event.ctrlKey) {
					// Ctrl+wheel over a diagram never zooms the page, also when the browser targets
					// the event at the SVG root instead of an element handling its own zoom.
					event.preventDefault();
				}
				if (_diagram == null || isFixedView()) {
					// Neither scrolled nor zoomed as a whole, the scroll is left to the page.
					return;
				}
				if (event.ctrlKey) {
					double delta = event.deltaY == 0 ? event.deltaX : event.deltaY;
					double direction = JsMath.sign(delta);

					int zL = (direction < 0 ? _zoomLevel : _zoomLevel - 10);
					int level = JsMath.trunc(zL / 100);

					double factor = direction / (JsMath.pow(2, level) * (-10));
					if (zL < 100) {
						factor = factor * 2;
					}
					zoomSVG(factor, event.offsetX, event.offsetY, true);
				} else if (event.shiftKey) {
					double scrollFactor = getWheelScrollFactor(event);
					double deltaX = event.deltaY * scrollFactor;
					double deltaY = event.deltaX * scrollFactor;
					panSVG(deltaX, deltaY, false);
				} else {
					double scrollFactor = getWheelScrollFactor(event);
					double deltaX = event.deltaX * scrollFactor;
					double deltaY = event.deltaY * scrollFactor;
					panSVG(deltaX, deltaY, false);
				}
				event.stopImmediatePropagation();
				event.preventDefault();
			}
		};

		_resetZoom = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				KeyboardEvent event = (KeyboardEvent) evt;
				if (event.key == "0" && event.ctrlKey) {
					zoomSVG(1, 0, 0, true);
				}
			}
		};

		_mouseEnter = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				DomGlobal.window.addEventListener("keyup", _resetZoom);
			}
		};

		_mouseLeave = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				DomGlobal.window.removeEventListener("keyup", _resetZoom);
			}
		};

		_control.addEventListener("dragstart", _startDraggingSVG);
		_control.addEventListener("drop", _dropSVG);
		_control.addEventListener("dragend", _endDraggingSVG);
		_control.addEventListener("wheel", _zoomOrScrollSVG);
		_control.addEventListener("pointerenter", _mouseEnter);
		_control.addEventListener("pointerleave", _mouseLeave);

		setupDragListeners();
	}

	private void setupDragListeners() {
		_dragHandler = new DragHandler(this, _svg);
		_selectionRectangle = new SelectionRectangle(this, _svg);

		Element svgElement = Js.cast(_svg.getElement());

		_pointerDown = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				PointerEvent pe = (PointerEvent) evt;
				// Only handle left mouse button (button 0).
				if (pe.button != 0) {
					return;
				}
				if (_selectionRectangle.onDown(pe)) {
					// Ctrl+drag draws a selection rectangle, Ctrl+click is left to the elements.
					return;
				}
				Element target = (Element) pe.target;
				if (_dragHandler.isPending()) {
					// The release of the previous press went elsewhere.
					cancelGesture();
				}
				if (_dragHandler.tryStart(pe.clientX, pe.clientY, pe.pointerId, target)) {
					pe.stopPropagation();
					pe.preventDefault();
				}
			}
		};

		_pointerMove = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				PointerEvent pe = (PointerEvent) evt;
				if (_selectionRectangle.onMove(pe)) {
					pe.stopPropagation();
					pe.preventDefault();
				} else if (_dragHandler.isActive() && pe.buttons == 0) {
					// The release of a pending press went elsewhere.
					cancelGesture();
				} else if (_dragHandler.isActive()) {
					_dragHandler.onMove(pe.clientX, pe.clientY);
					pe.stopPropagation();
					pe.preventDefault();
				} else {
					// Hover feedback: show resize/move cursors.
					String cursor = _dragHandler.detectCursor(pe.clientX, pe.clientY,
						(elemental2.dom.Element) pe.target);
					_svg.getElement().getStyle().setProperty("cursor", cursor);
				}
			}
		};

		_pointerUp = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				if (_selectionRectangle.onUp((PointerEvent) evt)) {
					evt.stopPropagation();
					evt.preventDefault();
					return;
				}
				if (!_dragHandler.commit()) {
					// No drag happened, the release completes a click.
					applyPendingResize();
					return;
				}
				PointerEvent pe = (PointerEvent) evt;
				suppressNextClick();
				// Send the model changes (start/end/rowId) to the server.
				onChange();
				// Re-layout and re-render from the updated model, for the size the control has now.
				if (_resizePending) {
					onResize();
				} else {
					relayout();
				}
				pe.stopPropagation();
				pe.preventDefault();
			}
		};

		_keyDownEsc = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				if (!_dragHandler.isActive()) {
					return;
				}
				KeyboardEvent ke = (KeyboardEvent) evt;
				if ("Escape".equals(ke.key)) {
					cancelGesture();
					ke.stopPropagation();
					ke.preventDefault();
				}
			}
		};

		svgElement.addEventListener("pointerdown", _pointerDown);
		svgElement.addEventListener("pointermove", _pointerMove);
		svgElement.addEventListener("pointerup", _pointerUp);
		DomGlobal.window.addEventListener("keydown", _keyDownEsc);

		_buttonDefault = evt -> {
			MouseButton button = button((MouseEvent) evt);
			if (button == null || button == MouseButton.LEFT) {
				return;
			}
			if (DiagramOperations.isButtonTaken(elementsAt((Element) evt.target, svgElement), button)) {
				evt.preventDefault();
				if (CONTEXT_MENU_EVENT.equals(evt.type)) {
					evt.stopPropagation();
				}
			}
		};
		svgElement.addEventListener(MOUSE_DOWN_EVENT, _buttonDefault);
		svgElement.addEventListener(CONTEXT_MENU_EVENT, _buttonDefault);

		_pointerOverItem = evt -> setHoveredItem(itemId((Element) evt.target));
		_pointerLeaveDiagram = evt -> setHoveredItem(null);
		svgElement.addEventListener(POINTER_OVER_EVENT, _pointerOverItem);
		svgElement.addEventListener(POINTER_LEAVE_EVENT, _pointerLeaveDiagram);
	}

	/**
	 * The mouse button the given event is about, {@code null} for a button without meaning in a
	 * diagram.
	 *
	 * <p>
	 * A context menu requested by the keyboard or by a long touch is no event of the
	 * {@link MouseButton#RIGHT right} button.
	 * </p>
	 */
	private static MouseButton button(MouseEvent event) {
		switch ((int) event.button) {
			case 0:
				return MouseButton.LEFT;
			case 1:
				return MouseButton.MIDDLE;
			case 2:
				return MouseButton.RIGHT;
			default:
				return null;
		}
	}

	/**
	 * The ID of the item drawn by the given element or one of its ancestors, see
	 * {@link GanttLayoutOperations#ITEM_ID_ATTR}, {@code null} if there is none.
	 */
	private static String itemId(Element target) {
		if (target == null) {
			return null;
		}
		Element item = target.closest(ITEM_SELECTOR);
		return item == null ? null : item.getAttribute(GanttLayoutOperations.ITEM_ID_ATTR);
	}

	private void setHoveredItem(String itemId) {
		if (itemId == null ? _hoveredItem == null : itemId.equals(_hoveredItem)) {
			return;
		}
		_hoveredItem = itemId;
		updateEdgeHighlight();
	}

	/**
	 * Marks the edges of the item under the pointer and of the selected items as
	 * {@link GanttLayoutOperations#EDGE_RELATED_CSS_CLASS related}, and only those.
	 *
	 * <p>
	 * An edge names the items it connects (see {@link GanttLayoutOperations#EDGE_SOURCE_ATTR},
	 * {@link GanttLayoutOperations#EDGE_TARGET_ATTR}). Called whenever the item under the pointer
	 * changes and after each drawing, so that the marks follow the selection and survive a new
	 * layout.
	 * </p>
	 */
	private void updateEdgeHighlight() {
		if (_svg == null) {
			return;
		}
		Element svgElement = Js.cast(_svg.getElement());
		NodeList<Element> edges = svgElement.querySelectorAll(EDGE_SELECTOR);
		if (edges.length == 0) {
			return;
		}
		Set<String> related = new HashSet<>();
		if (_hoveredItem != null) {
			related.add(_hoveredItem);
		}
		NodeList<Element> selected = svgElement.querySelectorAll(SELECTED_SELECTOR);
		for (int n = 0; n < selected.length; n++) {
			String id = itemId(selected.item(n));
			if (id != null) {
				related.add(id);
			}
		}
		for (int n = 0; n < edges.length; n++) {
			Element edge = edges.item(n);
			boolean isRelated = related.contains(edge.getAttribute(GanttLayoutOperations.EDGE_SOURCE_ATTR))
				|| related.contains(edge.getAttribute(GanttLayoutOperations.EDGE_TARGET_ATTR));
			if (isRelated) {
				edge.classList.add(GanttLayoutOperations.EDGE_RELATED_CSS_CLASS);
			} else {
				edge.classList.remove(GanttLayoutOperations.EDGE_RELATED_CSS_CLASS);
			}
		}
	}

	/**
	 * The element the user can select that is drawn by the given DOM element or by one of its
	 * ancestors within the diagram, <code>null</code> if there is none.
	 */
	private Widget findSelectable(Element target) {
		for (Widget widget : elementsAt(target, Js.cast(_svg.getElement()))) {
			if (SelectionUtil.isSelectable(widget)) {
				return widget;
			}
		}
		return null;
	}

	/**
	 * The elements of the diagram that are drawn by the given DOM element or by one of its ancestors
	 * within the given drawing, the innermost one first.
	 */
	static List<Widget> elementsAt(Element target, Element svgElement) {
		List<Widget> result = new ArrayList<>();
		for (Element element = target; element != null && element != svgElement; element = element.parentElement) {
			Object widget = getAttachedWidget(element);
			if (widget instanceof Widget) {
				result.add((Widget) widget);
			}
		}
		return result;
	}

	/**
	 * The ID of the selectable element drawn by the given DOM element or by one of its ancestors, as
	 * a string.
	 *
	 * @param target
	 *        The DOM element a context menu is requested on.
	 * @return The ID the {@link FlowControlCommon#CMD_CONTEXT_MENU} names the element with,
	 *         {@code null} for the empty area of the diagram.
	 */
	@JsMethod
	public String selectableAt(Element target) {
		Widget widget = _scope == null ? null : findSelectable(target);
		return widget == null ? null : Integer.toString(_scope.id(widget));
	}

	/**
	 * Marks the element an open context menu belongs to, and only this one.
	 *
	 * <p>
	 * The mark is a CSS class of the drawing alone: neither the diagram nor its selection change, so
	 * it is neither sent to the server nor part of an exported diagram.
	 * </p>
	 *
	 * @param nodeId
	 *        The ID of the element, see {@link #selectableAt(Element)}, {@code null} to mark none.
	 */
	@JsMethod
	public void setMenuTarget(String nodeId) {
		_menuTarget = nodeId;
		updateMenuTarget();
	}

	/**
	 * Marks the {@link #_menuTarget}. Called whenever it changes and after each drawing, which drops
	 * the mark of the elements drawn anew.
	 */
	private void updateMenuTarget() {
		Element svgElement = Js.cast(_svg.getElement());
		NodeList<Element> marked = svgElement.querySelectorAll("." + MENU_TARGET_CSS_CLASS);
		for (int n = 0; n < marked.length; n++) {
			marked.item(n).classList.remove(MENU_TARGET_CSS_CLASS);
		}
		if (_menuTarget == null || _scope == null) {
			return;
		}
		SharedGraphNode node = _scope.index().get(Integer.valueOf(_menuTarget));
		String clientId = node instanceof Widget ? ((Widget) node).getClientId() : null;
		// An element of a diagram replaced meanwhile, or one that is currently not drawn, is not
		// marked.
		Element element = clientId == null ? null : DomGlobal.document.getElementById(clientId);
		if (element != null) {
			element.classList.add(MENU_TARGET_CSS_CLASS);
		}
	}

	/**
	 * Keeps the click the browser fires after the release of a drag gesture from reaching the
	 * element under the mouse: the drag ends there, it does not click it.
	 */
	void suppressNextClick() {
		Element svgElement = Js.cast(_svg.getElement());
		EventListener[] suppress = new EventListener[1];
		suppress[0] = new EventListener() {
			@Override
			public void handleEvent(Event evt) {
				evt.stopPropagation();
				evt.preventDefault();
				svgElement.removeEventListener("click", suppress[0], true);
			}
		};
		svgElement.addEventListener("click", suppress[0], true);

		// The click follows the release immediately, if at all.
		DomGlobal.setTimeout(args -> svgElement.removeEventListener("click", suppress[0], true), 0);
	}

	/**
	 * Injects a <code>&lt;style&gt;</code> element into the SVG for the drag source CSS class.
	 */
	private void injectDragStyles() {
		OMSVGElement style = (OMSVGElement) _svgDoc.createElementNS("http://www.w3.org/2000/svg", "style");
		style.getElement().setInnerText(
			"." + DragHandler.DRAG_SOURCE_CLASS + " { opacity: 0.3; pointer-events: none; }");
		_svg.insertBefore(style, _svg.getFirstChild());
	}

	/**
	 * Lays the diagram out again when web fonts used by its text finish loading.
	 *
	 * <p>
	 * Text is measured in the font it is drawn with. While a web font is still loading, the browser
	 * measures in a fallback font, so a layout made before the font was available reserves the
	 * wrong space for its text. When fonts are still loading at the first layout, the diagram is
	 * laid out again as soon as they are ready; fonts requested later (e.g. by text drawn in a font
	 * not used so far) cause a new layout when they have been loaded.
	 * </p>
	 *
	 * <p>
	 * The report of the browser does not tell whether a font used by the diagram is new: Chrome
	 * reports all fonts of the page again whenever a style sheet is added or removed, which some
	 * component libraries do for every component they display the first time. Whether a new layout
	 * is necessary is therefore decided by measuring, see {@link MeasuredTexts#isOutdated()}.
	 * </p>
	 */
	private void setupFontLoadListener() {
		FontFaceSet fonts = DomGlobal.document.fonts;
		if (fonts == null) {
			return;
		}

		_fontsLoaded = evt -> scheduleFontCheck();
		fonts.addEventListener(FONTS_LOADING_DONE_EVENT, _fontsLoaded);

		if (!FONTS_STATUS_LOADED.equals(fonts.getStatus())) {
			fonts.getReady().then(ready -> {
				scheduleFontCheck();
				return null;
			});
		}
	}

	/**
	 * Schedules a single check whether loaded fonts require a new layout.
	 *
	 * <p>
	 * The end of a font load is reported both by the {@link #FONTS_LOADING_DONE_EVENT} and by the
	 * fulfilled {@link FontFaceSet#getReady()} promise, both are answered by one check.
	 * </p>
	 */
	private void scheduleFontCheck() {
		if (_fontCheckScheduled) {
			return;
		}
		_fontCheckScheduled = true;
		DomGlobal.setTimeout(args -> {
			_fontCheckScheduled = false;
			if (!DomGlobal.document.contains(_control)) {
				return;
			}
			_renderContext.updateDefaultFont();
			if (!_measuredTexts.isOutdated()) {
				return;
			}
			if (_dragHandler != null && _dragHandler.isActive()) {
				// The drag works on the current drawing, it is laid out again when the gesture
				// ends.
				_relayoutPending = true;
				return;
			}
			relayout();
		}, 0);
	}

	private void setupResizeObserver() {
		ResizeObserverCallback resize = new ResizeObserverCallback() {
			@Override
			public Object onInvoke(JsArray<ResizeObserverEntry> p0, ResizeObserver p1) {
				if (!DomGlobal.document.contains(_control)) {
					_observer.disconnect();
				} else {
					float width = _control.clientWidth;
					float height = _control.clientHeight;
					if (width != 0 && height != 0 && (width != _controlW || height != _controlH)) {
						_newCtrlW = width;
						_newCtrlH = height;
						if (_dragHandler != null && _dragHandler.isActive()) {
							// The drag works on the current drawing, it is laid out again when the
							// gesture ends.
							_resizePending = true;
						} else {
							onResize();
						}
					}
				}
				return null;
			}
		};

		_observer = new ResizeObserver(resize);
		_observer.observe(_control);
	}

	/**
	 * Cancels the gesture of the {@link DragHandler} and lays the diagram out for a size change
	 * that happened meanwhile.
	 */
	private void cancelGesture() {
		_dragHandler.cancel();
		applyPendingResize();
	}

	/**
	 * Lays the diagram out for a size change of the control, for fonts loaded, or for a change made
	 * by the server while a gesture of the {@link DragHandler} was in progress.
	 */
	private void applyPendingResize() {
		if (_resizePending) {
			onResize();
		} else if (_relayoutPending) {
			relayout();
		}
	}

	/**
	 * Lays the diagram out for the size the control has now and adapts the view box to it.
	 *
	 * <p>
	 * As long as the user has not chosen a section of the diagram, the whole diagram is fitted into
	 * the new size, see {@link DiagramView#isFitted()}. A chosen section keeps its scale, the view
	 * box grows or shrinks by the change in size. The changed view box is not sent to the server, a
	 * size change of the browser is no change of the diagram.
	 * </p>
	 */
	void onResize() {
		_resizePending = false;
		if (_diagram == null || _viewbox == null) {
			_controlW = _newCtrlW;
			_controlH = _newCtrlH;
			return;
		}

		if (_scope != null && _scope.hasChanges()) {
			// Send the user's pending changes, the layout drops the changes it makes itself.
			onChange();
		}

		_resizing = true;
		try {
			boolean firstDisplay = _controlW <= 0 || _controlH <= 0;
			if (firstDisplay || isFixedView() || _view.isFitted()) {
				_controlW = _newCtrlW;
				_controlH = _newCtrlH;
				relayout();
				show(_view.fitAgain(_diagram, _controlW, _controlH));
				calcZoomLevel(false);
			} else if (JsMath.abs(_viewbox.getWidth() - _controlW) < 0.5) {
				// Shown unscaled.
				_controlW = _newCtrlW;
				_controlH = _newCtrlH;
				relayout();
				_viewbox.setWidth(_controlW);
				_viewbox.setHeight(_controlH);
				// Keep the visible section within the diagram.
				panSVG(0, 0, true);
				calcZoomLevel(false);
			} else {
				// Adapts the view box to the new size first, the layout then uses that size.
				zoomSVG(0, 0, 0, false);
				relayout();
			}
		} finally {
			_resizing = false;
		}
	}

	private void subscribeToServerUpdates() {
		_stateListener = state -> onServerState(state);
		ReactBridge.subscribe(_controlId, _stateListener);
	}

	/**
	 * Applies a server state update received via SSE.
	 *
	 * <p>
	 * A new serialization in the {@link #DIAGRAM_STATE} state replaces the displayed diagram (in
	 * the section shown so far, if the {@link #KEEP_VIEW_STATE} says so), a
	 * {@link #DIAGRAM_PATCH_STATE} patch changes it. A full state carries the serialization the
	 * displayed diagram was read from as long as the server did not replace the diagram: it is not
	 * read again then, since the patches applied after reading it are part of the displayed diagram.
	 * </p>
	 *
	 * @param state
	 *        The changed part of the control's state, or its full state.
	 */
	@JsMethod
	public void onServerState(Object state) {
		String diagramJson = extractString(state, DIAGRAM_STATE);
		if (diagramJson != null && !diagramJson.equals(_diagramJson)) {
			showDiagram(diagramJson, extractBoolean(state, KEEP_VIEW_STATE));
		}

		String patch = extractString(state, DIAGRAM_PATCH_STATE);
		if (patch == null || patch.isEmpty()) {
			return;
		}

		DomGlobal.console.info("Apply server-side patch: " + patch);

		if (_scope == null) {
			DomGlobal.console.error("No scope available for applying patch.");
			return;
		}

		try (JsonReader json = new JsonReader(new StringR(patch))) {
			_processServerUpdate = true;
			try {
				_scope.applyChanges(json);
				showServerChanges();
				_scope.dropChanges();
			} finally {
				// Layout and drawing change the model, too.
				_dirtyNodes.clear();
				_layoutOutdated = false;
				_processServerUpdate = false;
			}
		} catch (IOException ex) {
			DomGlobal.console.error("Unable to apply diagram patch: " + ex.getMessage());
		}
	}

	/**
	 * Displays the changes made to the diagram by an update from the server: lays the diagram out
	 * again, if {@link #_layoutOutdated required}, otherwise draws only the {@link #_dirtyNodes
	 * changed elements}.
	 */
	private void showServerChanges() {
		if (_layoutOutdated) {
			if (_dragHandler != null && _dragHandler.isActive()) {
				// The drag works on the current drawing, it is laid out again when the gesture ends.
				_relayoutPending = true;
			} else {
				relayout();
			}
		} else if (!_dirtyNodes.isEmpty()) {
			applyScopeChanges(_dirtyNodes);
		}
	}

	/**
	 * The string value of the given key in the given SSE state object, <code>null</code> if it has
	 * none.
	 */
	private static native String extractString(Object state, String key) /*-{
		if (state && typeof state[key] === 'string') {
			return state[key];
		}
		return null;
	}-*/;

	/**
	 * The boolean value of the given key in the given SSE state object, <code>false</code> if it
	 * has none.
	 */
	private static native boolean extractBoolean(Object state, String key) /*-{
		return !!(state && state[key] === true);
	}-*/;

	/**
	 * Pans the SVG (moves the viewbox) to show a given element in the center.
	 *
	 * @param elementToPanTo
	 *        The element the viewbox should be moved to.
	 */
	public void panIntoView(Element elementToPanTo) {
		SVGGElement element = (SVGGElement) _svg.getElementById(elementToPanTo.id).getElement();
		OMSVGRect bbox = element.getBBox();
		OMSVGMatrix ctm = element.getCTM();
		double factorX = JsMath.sqrt(ctm.getA() * ctm.getA() + ctm.getB() * ctm.getB());
		double factorY = JsMath.sqrt(ctm.getC() * ctm.getC() + ctm.getD() * ctm.getD());
		if (factorX == 0 || factorY == 0) {
			return;
		}
		double left = ctm.getE() / factorX;
		double top = ctm.getF() / factorY;
		double deltaX = left + bbox.getCenterX() - (_viewbox.getCenterX() - _viewbox.getX());
		double deltaY = top + bbox.getCenterY() - (_viewbox.getCenterY() - _viewbox.getY());
		panSVG(deltaX, deltaY, true);
	}

	/**
	 * Computes the {@link #_zoomLevel} from the current view box.
	 *
	 * @param show
	 *        Whether to show the zoom level to the user for a moment.
	 */
	private void calcZoomLevel(boolean show) {
		int level = 0;
		double fract = 1;
		for (int i = 0; fract >= 1; i++) {
			if (_controlW == 0) {
				return;
			}
			level = i;
			fract = 2 - (_viewbox.getWidth() / _controlW) * JsMath.pow(2, level);
		}
		double factor;
		if (level == 0) {
			factor = _controlW / _viewbox.getWidth();
		} else {
			factor = level + fract;
		}
		_zoomLevel = JsMath.round(factor * 100);

		if (!show) {
			return;
		}

		_zoomDisplay.textContent = "Zoom: " + _zoomLevel + "%";
		_zoomDisplay.classList.remove(INVISIBLE_CSS_CLASS);

		_hideZoomDisplay.cancel();
		_hideZoomDisplay.schedule(5 * 1000);
	}

	private double getFactor() {
		float zL = _zoomLevel;
		float level = JsMath.trunc(zL / 100);
		float fract = (float) JsNumber.parseFloat(new JsNumber((zL / 100) - level).toFixed(2));
		return level == 0 ? _viewbox.getWidth() / _controlW
			: (2 - fract) / JsMath.pow(2, level);
	}

	/**
	 * The number of pixels a single delta unit of the given wheel event stands for.
	 *
	 * <p>
	 * Pixel steps ({@link WheelEvent#DOM_DELTA_PIXEL}) count as delivered, a line step
	 * ({@link WheelEvent#DOM_DELTA_LINE}) is the font size of the page, and a page step
	 * ({@link WheelEvent#DOM_DELTA_PAGE}) is the visible height of the diagram.
	 * </p>
	 */
	private double getWheelScrollFactor(WheelEvent event) {
		int deltaMode = event.deltaMode;
		if (deltaMode == WheelEvent.DOM_DELTA_LINE) {
			return getLineHeight();
		} else if (deltaMode == WheelEvent.DOM_DELTA_PAGE) {
			return _control.clientHeight;
		} else {
			return 1;
		}
	}

	/**
	 * The computed font size of the page root in pixels, the length of a wheel line step.
	 */
	private static double getLineHeight() {
		ViewCSS view = Js.uncheckedCast(DomGlobal.window);
		CSSStyleDeclaration style = view.getComputedStyle(DomGlobal.document.documentElement);
		String fontSize = style == null ? null : style.getPropertyValue(FONT_SIZE_PROPERTY);
		if (fontSize == null || fontSize.isEmpty()) {
			return DEFAULT_LINE_HEIGHT;
		}
		double size = JsNumber.parseFloat(fontSize);
		return JsNumber.isFinite(size) && size > 0 ? size : DEFAULT_LINE_HEIGHT;
	}

	/**
	 * Pans the displayed section of the SVG by changing the viewbox.
	 *
	 * @param panDeltaX
	 *        Pixels to pan the SVG by horizontally (x-axis).
	 * @param panDeltaY
	 *        Pixels to pan the SVG by vertically (y-axis).
	 * @param zoomApplied
	 *        Boolean if the current zoom factor is already applied to the delta values.
	 */
	void panSVG(double panDeltaX, double panDeltaY, boolean zoomApplied) {
		if (isFixedView()) {
			// Stays at the origin.
			return;
		}

		double factor = 1;
		if (!zoomApplied) {
			factor = getFactor();
		}

		float newX = (float) JsMath.max(0,
			JsMath.min(_viewbox.getX() + (panDeltaX * factor),
				_diagram.getRoot().getWidth() - _viewbox.getWidth()));
		float newY = (float) JsMath.max(0,
			JsMath.min(_viewbox.getY() + (panDeltaY * factor),
				_diagram.getRoot().getHeight() - _viewbox.getHeight()));
		if (newX == _viewbox.getX() && newY == _viewbox.getY()) {
			// Nothing moved, e.g. at the border of the diagram.
			return;
		}
		_viewbox.setX(newX);
		_viewbox.setY(newY);

		updateServerViewbox();
	}

	/**
	 * Changes the size of the view box by the given zoom factor around the given mouse position.
	 *
	 * @param zoomFactor
	 *        The fraction of the control size by which the view box shrinks (grows, if negative);
	 *        0 adapts the view box to a changed control size only, 1 or more resets it to the
	 *        control size.
	 * @param showZoomLevel
	 *        Whether to show the resulting zoom level to the user for a moment: for a zoom gesture
	 *        of the user, not for an adaption to a changed control size.
	 */
	void zoomSVG(double zoomFactor, double mouseX, double mouseY, boolean showZoomLevel) {
		if (_viewbox == null || isFixedView()) {
			return;
		}

		if (zoomFactor >= 1) {
			_viewbox.setWidth(_controlW);
			_viewbox.setHeight(_controlH);
			calcZoomLevel(showZoomLevel);
			panSVG(-_viewbox.getX(), -_viewbox.getY(), true);
		} else {
			float factor = (float) getFactor();
			float diffW = (_newCtrlW - _controlW) * factor;
			float diffH = (_newCtrlH - _controlH) * factor;
			float vbW = _viewbox.getWidth() + diffW;
			float vbH = _viewbox.getHeight() + diffH;
			_controlW = _newCtrlW;
			_controlH = _newCtrlH;
			float deltaW = (float) (_controlW * zoomFactor);
			float deltaH = (float) (_controlH * zoomFactor);
			float newVBW = vbW - deltaW;
			float newVBH = vbH - deltaH;

			if ((_zoomLevel < 100 && newVBW < _controlW) || (_zoomLevel > 100 && newVBW > _controlW)
				|| JsMath.abs(new JsNumber((newVBW - _controlW) / _controlW).toFixed(2)) < 0.05) {
				newVBW = _controlW;
				newVBH = _controlH;
			}

			float maxW = (float) _diagram.getRoot().getWidth();
			float maxH = (float) _diagram.getRoot().getHeight();
			if (maxW < newVBW && maxH < newVBH) {
				float ratio = _controlW / _controlH;
				if ((maxW / _controlW) < (maxH / _controlH)) {
					newVBH = (float) JsMath.max(maxH, JsMath.min(newVBH, _controlH));
					newVBW = (newVBH * ratio);
				} else {
					newVBW = (float) JsMath.max(maxW, JsMath.min(newVBW, _controlW));
					newVBH = (newVBW / ratio);
				}
			}

			if (!(newVBW > 0) || !(newVBH > 0)) {
				// A view box without area disables the rendering of the SVG.
				newVBW = _controlW;
				newVBH = _controlH;
			}

			_viewbox.setWidth(newVBW);
			_viewbox.setHeight(newVBH);

			calcZoomLevel(showZoomLevel);

			double deltaX = mouseX * zoomFactor;
			double deltaY = mouseY * zoomFactor;
			panSVG(deltaX, deltaY, true);
		}

		updateServerViewbox();
	}

	private void updateServerViewbox() {
		if (_resizing) {
			// Don't push viewBox changes to the model during resize — it would dirty the
			// scope and trigger a server round-trip, which causes a re-render loop.
			return;
		}
		_view.sectionChanged(_diagram, _controlW, _controlH, shownSection());
	}

	/**
	 * Re-computes the layout from the current model state within the current size of the control
	 * and re-renders the SVG.
	 *
	 * <p>
	 * Called after a drag commit to reflect the model changes visually, when an element requests a
	 * new layout, and after the control was resized. A section chosen by the user is kept, otherwise
	 * a diagram that changed its size is fitted again, see {@link DiagramView}.
	 * </p>
	 *
	 * <p>
	 * An element of the diagram that has the keyboard focus gets it back after the re-draw, if the
	 * re-drawn diagram contains an element with the same ID (e.g. a toggle that requested the new
	 * layout upon a key press).
	 * </p>
	 */
	void relayout() {
		if (_diagram == null) {
			return;
		}

		String focusedId = focusedElementId();

		layoutDiagram(_diagram);

		Section section = _view.afterLayout(_diagram, _controlW, _controlH, shownSection());

		// Clear all SVG children and re-draw.
		clearSvg();

		_diagram.draw(svgBuilder(), _measuredTexts, null);

		// Drawing writes the view box stored in the model.
		show(section);
		calcZoomLevel(false);

		// Re-inject the drag styles (lost during SVG clear).
		injectDragStyles();

		restoreFocus(focusedId);
		updateEdgeHighlight();
		updateMenuTarget();

		// Drop transient layout-induced scope changes.
		_scope.dropChanges();
		_scope.reset();
	}

	/**
	 * The ID of the element of the diagram that has the keyboard focus, or {@code null} if the
	 * focus is outside the diagram or on an element without ID.
	 */
	private String focusedElementId() {
		Element active = DomGlobal.document.activeElement;
		if (active == null) {
			return null;
		}
		Element svgElement = Js.cast(_svg.getElement());
		if (active == svgElement || !svgElement.contains(active)) {
			return null;
		}
		String id = active.id;
		return id == null || id.isEmpty() ? null : id;
	}

	/**
	 * Gives the keyboard focus to the element of the diagram with the given ID.
	 */
	private void restoreFocus(String focusedId) {
		if (focusedId == null) {
			return;
		}
		Element svgElement = Js.cast(_svg.getElement());
		Element focused = svgElement.querySelector("[id=\"" + focusedId + "\"]");
		if (focused != null) {
			Js.<HTMLElement> uncheckedCast(focused).focus();
		}
	}

	void onChange(Object... args) {
		try {
			String patch = takeChanges();
			if (patch == null) {
				DomGlobal.console.info("No update sent because there are no changes.");
				return;
			}

			if (!DomGlobal.document.contains(_control)) {
				DomGlobal.console.info(
					"Cancel sending update of patch, because control was removed from client: ", patch);
				_observer.disconnect();
				return;
			}

			DomGlobal.console.info("Sending updates: ", patch);

			sendUpdateCommand(patch);
		} finally {
			_scope.reset();
		}
	}

	/**
	 * Draws the changed elements and takes the changes not sent to the server so far.
	 *
	 * @return The patch with the changes, {@code null} if there are none.
	 */
	private String takeChanges() {
		if (!_scope.hasChanges()) {
			return null;
		}
		applyScopeChanges(_scope.getDirty());
		return createPatch();
	}

	private String createPatch() {
		try {
			StringW buffer = new StringW();
			_scope.createPatch(new de.haumacher.msgbuf.json.JsonWriter(buffer));

			return buffer.toString();
		} catch (IOException ex) {
			DomGlobal.console.error("Failed to create update patch.", ex);
			return "[]";
		}
	}

	private void applyScopeChanges(Collection<? extends SharedGraphNode> dirtyNodes) {
		SvgWriter updateWriter = new SVGBuilder(_svgDoc, _svg, _nextId, this::onRelayoutRequest) {

			@Override
			protected void linkModel(OMSVGElement svgElement, Object model) {
				// A sub-widget not found in the DOM is drawn anew and needs an ID and its widget,
				// like in a full draw.
				link(svgElement, model);
			}

			/** Cache of OMSVGElement wrappers detached during update. */
			private Map<String, OMSVGElement> _idCache = null;

			/** Nesting depth tracker for cache lifecycle. */
			private int _updateDepth = 0;

			@Override
			public void write(Drawable element) {
				if (_idCache != null && element instanceof Widget) {
					String id = ((Widget) element).getClientId();
					if (id != null) {
						OMSVGElement cached = _idCache.remove(id);
						if (cached != null) {
							// Re-insert preserved sub-widget at current position.
							getParent().appendChild(cached);
							return;
						}
					}
				}
				// New sub-widget: draw it for real.
				super.write(element);
			}

			// --- Hierarchical begin/end (change parent) ---

			@Override
			public void beginGroup() {
				if (_updateDepth > 0) _updateDepth++;
				super.beginGroup();
			}

			@Override
			public void attachModel(Object model) {
				if (_updateDepth == 0) {
					// The changed widget itself, it keeps its element.
					beginUpdate((Widget) model);
				} else {
					super.attachModel(model);
				}
			}

			@Override
			public void endGroup() {
				endUpdatedScope();
				super.endGroup();
			}

			@Override
			public void beginClipPath() {
				if (_updateDepth > 0) _updateDepth++;
				super.beginClipPath();
			}

			@Override
			public void endClipPath() {
				endUpdatedScope();
				super.endClipPath();
			}

			// Note: beginPath/Polyline/Polygon no longer take model parameters.
			// Model attachment is handled via attachModel() which does the
			// element lookup for incremental updates.

			// --- Shared logic ---

			private void endUpdatedScope() {
				if (_updateDepth > 0) {
					_updateDepth--;
					if (_updateDepth == 0) {
						// Update of the looked-up element is complete.
						_idCache = null;
					}
				}
			}

			/**
			 * Continues drawing in the element the given widget has been drawn to, instead of the
			 * group just begun.
			 */
			private void beginUpdate(Widget model) {
				OMSVGElement existing = getDoc().getElementById(model.getClientId());

				OMSVGElement begun = getParent();
				begun.getParentNode().removeChild(begun);

				// Cache all ID'd descendant wrappers before clearing.
				_idCache = new HashMap<>();
				collectIdDescendants(existing);

				// Clear all children — anonymous structure will be redrawn.
				OMNode child;
				while ((child = existing.getFirstChild()) != null) {
					existing.removeChild(child);
				}

				setParent(existing);
				_updateDepth = 1;
			}

			private void collectIdDescendants(OMSVGElement parent) {
				for (OMNode node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
					if (!(node instanceof OMSVGElement)) continue;
					OMSVGElement child = (OMSVGElement) node;
					String childId = child.getId();
					if (childId != null && !childId.isEmpty()) {
						_idCache.put(childId, child);
						// Don't recurse into ID'd elements —
						// they manage their own children.
					} else {
						collectIdDescendants(child);
					}
				}
			}
		};

		String focusedId = focusedElementId();

		Set<Widget> changed = new LinkedHashSet<>();
		for (SharedGraphNode dirty : dirtyNodes) {
			if (dirty instanceof Widget && ((Widget) dirty).getClientId() != null) {
				changed.addAll(((Widget) dirty).drawnTogether());
			}
		}
		for (Widget widget : changed) {
			// An element that is not displayed has nothing to update, e.g. one in a variant of a
			// level of detail that is not shown.
			if (widget.getClientId() != null && _svgDoc.getElementById(widget.getClientId()) != null) {
				widget.draw(updateWriter);
			}
		}

		// Moving an element while its container is redrawn takes the focus from it.
		restoreFocus(focusedId);
		updateEdgeHighlight();
		updateMenuTarget();
	}

	private SVGBuilder svgBuilder() {
		return new SVGBuilder(_svgDoc, _svg, _nextId, this::onRelayoutRequest) {
			@Override
			protected void linkModel(OMSVGElement svgElement, Object model) {
				link(svgElement, model);
			}

		};
	}

	/**
	 * Displays a change an element of the diagram made that requires a new layout, e.g. collapsed
	 * rows or a zoomed time axis.
	 */
	private void onRelayoutRequest() {
		relayout();
		onChange();
	}

	/**
	 * Gives a drawn element of a model widget a new ID, stores it as client ID of the widget, and
	 * attaches the widget to the element, so that events on the element find the widget.
	 */
	private void link(OMSVGElement svgElement, Object model) {
		String id = _nextId.createId();
		svgElement.setId(id);
		((Widget) model).setClientId(id);
		attachWidget(svgElement.getElement(), model);
	}

	/**
	 * Attaches a model Widget to a DOM element as a JS property for fast lookup.
	 * The widget travels with the DOM element — no external map needed.
	 */
	private static native void attachWidget(com.google.gwt.dom.client.Element element, Object widget) /*-{
		element.__tlWidget = widget;
	}-*/;

	/**
	 * Retrieves the model Widget attached to a DOM element, or {@code null}.
	 */
	static native Object getAttachedWidget(elemental2.dom.Element element) /*-{
		return element.__tlWidget || null;
	}-*/;

	/**
	 * Walks DOM parent chain from event target to find a {@link com.top_logic.react.flow.data.GanttLayout}.
	 * Returns {@code null} if the event target is not inside such a layout.
	 */
	@SuppressWarnings("unusable-by-js")
	@Override
	public void processClick(ClickTarget node, List<MouseButton> pressedButtons) {
		int nodeId = _scope.id(node);
		List<String> buttons = pressedButtons.stream().map(x -> x.name()).collect(Collectors.toList());
		JavaScriptObject args = createClickArgs(FlowControlCommon.ARG_NODE_ID, nodeId,
			FlowControlCommon.ARG_MOUSE_BUTTONS, toJsStringArray(buttons));

		// The click must not overtake the selection it made.
		String patch = takeChanges();
		if (patch != null) {
			setString(args, FlowControlCommon.ARG_PATCH, patch);
		}
		send(FlowControlCommon.CMD_DISPATCH_CLICK, args, false);
	}

	private void sendUpdateCommand(String patch) {
		JavaScriptObject args = JavaScriptObject.createObject();
		setString(args, FlowControlCommon.ARG_PATCH, patch);
		// Pan, zoom and selection changes are no action the user waits for.
		send(FlowControlCommon.CMD_UPDATE, args, true);
	}

	/**
	 * Sends a command to the server-side control, unless this control is destroyed.
	 */
	private void send(String command, JavaScriptObject args, boolean background) {
		if (_sender != null) {
			_sender.send(command, args, background);
		}
	}

	private static native JavaScriptObject createClickArgs(String nodeIdKey, int nodeId, String buttonsKey,
			JavaScriptObject mouseButtons) /*-{
		var args = {};
		args[nodeIdKey] = nodeId;
		args[buttonsKey] = mouseButtons;
		return args;
	}-*/;

	private static native void setString(JavaScriptObject obj, String key, String value) /*-{
		obj[key] = value;
	}-*/;

	private static native JavaScriptObject toJsStringArray(List<String> input) /*-{
		var arr = [];
		var iter = input.@java.util.List::iterator()();
		while (iter.@java.util.Iterator::hasNext()()) {
			arr.push(iter.@java.util.Iterator::next()());
		}
		return arr;
	}-*/;

	/**
	 * The target of a drop at the given point of the screen, and the point in the coordinate system
	 * of that target.
	 *
	 * <p>
	 * The target is the innermost element under the pointer that is a drop region or a
	 * {@link Widget#isDropTarget() drop target} - an element with a user object. A drop region
	 * without a user object stands for the diagram as a whole, and so does the place beside them. The
	 * point is converted to diagram units through the inverse of the SVG's screen transformation, so
	 * it does not depend on zoom and scrolling; for an element it is relative to the element's upper
	 * left corner, for the diagram relative to its origin.
	 * </p>
	 *
	 * @param clientX
	 *        The horizontal position of the pointer, in client coordinates.
	 * @param clientY
	 *        The vertical position of the pointer, in client coordinates.
	 * @param findNode
	 *        Whether a drop is made onto an element at all; without, the target is always the
	 *        diagram as a whole.
	 * @return An object with the entries {@link #NODE_AT_NODE}, {@link #NODE_AT_X} and
	 *         {@link #NODE_AT_Y}, for the diagram as a whole the {@link #NODE_AT_REGION}, and for an
	 *         element in addition its place on the screen in
	 *         {@link #NODE_AT_LEFT}, {@link #NODE_AT_TOP}, {@link #NODE_AT_WIDTH} and
	 *         {@link #NODE_AT_HEIGHT}.
	 */
	@SuppressWarnings("unusable-by-js")
	@JsMethod
	public JavaScriptObject nodeAt(double clientX, double clientY, boolean findNode) {
		JavaScriptObject result = JavaScriptObject.createObject();
		OMSVGMatrix ctm = _svg.getScreenCTM();
		if (ctm == null) {
			setNull(result, NODE_AT_NODE);
			setDouble(result, NODE_AT_X, 0);
			setDouble(result, NODE_AT_Y, 0);
			return result;
		}
		OMSVGMatrix inverse = ctm.inverse();
		double x = clientX * inverse.getA() + clientY * inverse.getC() + inverse.getE();
		double y = clientX * inverse.getB() + clientY * inverse.getD() + inverse.getF();

		Element svgElement = Js.cast(_svg.getElement());
		boolean findInnermost = findNode || hasRegionWithArguments();
		JavaScriptObject elements = findInnermost ? attachedElements(svgElement) : null;
		Box target = findInnermost ? innermostAt(svgElement, elements, clientX, clientY) : null;
		if (target == null || !findNode || !target.isDropTarget()) {
			// The diagram as a whole.
			setNull(result, NODE_AT_NODE);
			if (isRegionWithArguments(target)) {
				setString(result, NODE_AT_REGION, Integer.toString(_scope.id(target)));
			}
			setDouble(result, NODE_AT_X, x);
			setDouble(result, NODE_AT_Y, y);
			return result;
		}

		// The point and the place of the node in the coordinate system the node was laid out in.
		Element system = coordinateSystem(svgElement, elements, target);
		setString(result, NODE_AT_NODE, Integer.toString(_scope.id(target)));
		setDouble(result, NODE_AT_X, localX(system, clientX, clientY) - target.getX());
		setDouble(result, NODE_AT_Y, localY(system, clientX, clientY) - target.getY());
		double left = screenX(system, target.getX(), target.getY());
		double top = screenY(system, target.getX(), target.getY());
		setDouble(result, NODE_AT_LEFT, left);
		setDouble(result, NODE_AT_TOP, top);
		setDouble(result, NODE_AT_WIDTH,
			screenX(system, target.getX() + target.getWidth(), target.getY() + target.getHeight()) - left);
		setDouble(result, NODE_AT_HEIGHT,
			screenY(system, target.getX() + target.getWidth(), target.getY() + target.getHeight()) - top);
		return result;
	}

	/**
	 * The innermost element whose bounds contain the given point of the screen and that is a
	 * {@link DropRegion} or a {@link Widget#isDropTarget() drop target}.
	 *
	 * <p>
	 * The bounds count, not the painted pixels: a gap between the parts a node draws belongs to the
	 * node. An element is laid out in the coordinate system of the SVG it is drawn into - a layout
	 * may translate the elements it places -, so the point is compared in that system.
	 * </p>
	 *
	 * @return The element, {@code null} beside such elements.
	 */
	private Box innermostAt(Element svgElement, JavaScriptObject elements, double clientX, double clientY) {
		if (_diagram == null) {
			return null;
		}
		Box[] innermost = { null };
		int[] innermostDepth = { -1 };
		WidgetTraversal.visitAll(_diagram, widget -> {
			if (!(widget instanceof Box)) {
				return;
			}
			Box box = (Box) widget;
			if (!isDropCandidate(box)) {
				return;
			}
			Element system = coordinateSystem(svgElement, elements, box);
			if (!contains(box, localX(system, clientX, clientY), localY(system, clientX, clientY))) {
				return;
			}
			int depth = depth(box);
			if (depth > innermostDepth[0]) {
				innermost[0] = box;
				innermostDepth[0] = depth;
			}
		});
		return innermost[0];
	}

	/** Whether the diagram has a {@link DropRegion} a drop on the diagram as a whole has to name. */
	private boolean hasRegionWithArguments() {
		if (_diagram == null) {
			return false;
		}
		boolean[] found = { false };
		WidgetTraversal.visitAll(_diagram, widget -> found[0] |= isRegionWithArguments(widget));
		return found[0];
	}

	private static boolean isRegionWithArguments(Widget widget) {
		return widget instanceof DropRegion && ((DropRegion) widget).isWithArguments();
	}

	/**
	 * The SVG element whose coordinate system the given element was laid out in: the parent of the
	 * SVG element drawn for it, or else for the first element inside it, or else for the nearest
	 * element around it; the SVG itself where none is drawn.
	 *
	 * @param elements
	 *        The SVG elements drawn for the elements of the diagram, see
	 *        {@link #attachedElements(Element)}.
	 */
	private static Element coordinateSystem(Element svgElement, JavaScriptObject elements, Box box) {
		Element own = elementOf(elements, box);
		if (own != null) {
			return parentOrSvg(own, svgElement);
		}
		Element[] inner = { null };
		WidgetTraversal.visitContents(box, widget -> {
			if (inner[0] == null) {
				inner[0] = elementOf(elements, widget);
			}
		});
		if (inner[0] != null) {
			return parentOrSvg(inner[0], svgElement);
		}
		for (Widget parent = box.getParent(); parent instanceof Box; parent = ((Box) parent).getParent()) {
			Element outer = elementOf(elements, parent);
			if (outer != null) {
				return parentOrSvg(outer, svgElement);
			}
		}
		return svgElement;
	}

	private static Element parentOrSvg(Element element, Element svgElement) {
		Element parent = element.parentElement;
		return parent == null || !svgElement.contains(parent) ? svgElement : parent;
	}

	/**
	 * The first SVG element drawn for each element of the diagram, by element.
	 */
	private static native JavaScriptObject attachedElements(Element svgElement) /*-{
		var result = new Map();
		var all = svgElement.querySelectorAll('*');
		for (var n = 0; n < all.length; n++) {
			var widget = all[n].__tlWidget;
			if (widget && !result.has(widget)) {
				result.set(widget, all[n]);
			}
		}
		return result;
	}-*/;

	/**
	 * The SVG element drawn for the given element, {@code null} if there is none.
	 */
	private static native Element elementOf(JavaScriptObject elements, Object widget) /*-{
		return elements.get(widget) || null;
	}-*/;

	/**
	 * The horizontal coordinate of the given point of the screen in the user space of the given
	 * SVG element, {@code NaN} for an element that is not displayed.
	 */
	private static native double localX(Element element, double clientX, double clientY) /*-{
		var ctm = element.getScreenCTM();
		if (!ctm) {
			return NaN;
		}
		var m = ctm.inverse();
		return clientX * m.a + clientY * m.c + m.e;
	}-*/;

	/** Like {@link #localX(Element, double, double)}, the vertical coordinate. */
	private static native double localY(Element element, double clientX, double clientY) /*-{
		var ctm = element.getScreenCTM();
		if (!ctm) {
			return NaN;
		}
		var m = ctm.inverse();
		return clientX * m.b + clientY * m.d + m.f;
	}-*/;

	/**
	 * The horizontal position on the screen of the given point of the user space of the given SVG
	 * element.
	 */
	private static native double screenX(Element element, double x, double y) /*-{
		var m = element.getScreenCTM();
		return m ? x * m.a + y * m.c + m.e : NaN;
	}-*/;

	/** Like {@link #screenX(Element, double, double)}, the vertical position. */
	private static native double screenY(Element element, double x, double y) /*-{
		var m = element.getScreenCTM();
		return m ? x * m.b + y * m.d + m.f : NaN;
	}-*/;

	/**
	 * Whether the given element ends the search for the target of a drop: a {@link DropRegion}
	 * (without a user object, it stands for the diagram as a whole), or an element with a user
	 * object.
	 */
	private static boolean isDropCandidate(Box box) {
		return box.isDropTarget() || box instanceof DropRegion;
	}

	/**
	 * Whether the bounds of the given element contain the given point of the diagram.
	 */
	private static boolean contains(Box box, double x, double y) {
		return x >= box.getX() && x <= box.getX() + box.getWidth()
			&& y >= box.getY() && y <= box.getY() + box.getHeight();
	}

	/**
	 * The number of boxes the given one is nested in.
	 */
	private static int depth(Box box) {
		int result = 0;
		for (Widget parent = box.getParent(); parent instanceof Box; parent = ((Box) parent).getParent()) {
			result++;
		}
		return result;
	}

	private static native void setDouble(JavaScriptObject obj, String key, double value) /*-{
		obj[key] = value;
	}-*/;

	private static native void setNull(JavaScriptObject obj, String key) /*-{
		obj[key] = null;
	}-*/;

	/**
	 * Destroys this control, removing all event listeners and subscriptions.
	 */
	@JsMethod
	public void destroy() {
		ReactBridge.unsubscribe(_controlId, _stateListener);

		// A command of an unmounted control has no control to reach any more.
		_sender = null;

		if (_observer != null) {
			_observer.disconnect();
		}

		if (_fontsLoaded != null && DomGlobal.document.fonts != null) {
			DomGlobal.document.fonts.removeEventListener(FONTS_LOADING_DONE_EVENT, _fontsLoaded);
		}

		if (_hideZoomDisplay != null) {
			_hideZoomDisplay.cancel();
		}

		// Remove event listeners from the control element.
		_control.removeEventListener("dragstart", _startDraggingSVG);
		_control.removeEventListener("drop", _dropSVG);
		_control.removeEventListener("dragend", _endDraggingSVG);
		_control.removeEventListener("wheel", _zoomOrScrollSVG);
		_control.removeEventListener("pointerenter", _mouseEnter);
		_control.removeEventListener("pointerleave", _mouseLeave);

		// Clean up drag listeners.
		if (_svg != null) {
			Element svgElement = Js.cast(_svg.getElement());
			svgElement.removeEventListener("pointerdown", _pointerDown);
			svgElement.removeEventListener("pointermove", _pointerMove);
			svgElement.removeEventListener("pointerup", _pointerUp);
			svgElement.removeEventListener(MOUSE_DOWN_EVENT, _buttonDefault);
			svgElement.removeEventListener(CONTEXT_MENU_EVENT, _buttonDefault);
			svgElement.removeEventListener(POINTER_OVER_EVENT, _pointerOverItem);
			svgElement.removeEventListener(POINTER_LEAVE_EVENT, _pointerLeaveDiagram);
		}
		DomGlobal.window.removeEventListener("keydown", _keyDownEsc);

		// Cancel active drag if any.
		if (_dragHandler != null && _dragHandler.isActive()) {
			_dragHandler.cancel();
		}
		if (_selectionRectangle != null) {
			_selectionRectangle.cancel();
		}

		// Clean up global listeners.
		DomGlobal.window.removeEventListener("dragover", _panningSVG);
		DomGlobal.window.removeEventListener("keyup", _resetZoom);

		// Remove SVG and zoom display from the container so a re-mount starts clean.
		if (_svg != null) {
			_svg.getElement().removeFromParent();
		}
		if (_zoomDisplay != null) {
			_zoomDisplay.remove();
		}
	}

}
