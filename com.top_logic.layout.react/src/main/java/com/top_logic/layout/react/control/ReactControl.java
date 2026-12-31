/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.json.JsonConfigurationReader;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.state.ControlState;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.ObservedObjects;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.tool.execution.ExecutableState;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * A server-side control that mounts a {@code React} component on the client.
 *
 * <p>
 * The control renders a mount-point {@code <div>} (marked with {@link #MOUNT_ATTRIBUTE}) that the
 * client bridge discovers and mounts the component into. The component renders its root element
 * with the control ID as {@code id}. State updates are delivered via SSE.
 * </p>
 *
 * <p>
 * Subclasses handle client-side commands by declaring methods annotated with
 * {@link ReactCommandHandler @ReactCommandHandler}. See the annotation's documentation for the supported method
 * signatures.
 * </p>
 *
 * <p>
 * The {@link ReactContext} is provided at construction time, so ID allocation and SSE registration
 * happen immediately. Child {@link ReactControl}s embedded in the state are automatically
 * serialized during the initial render by delegating to {@link #writeAsChild(JsonWriter)} from
 * {@link #writeJsonValue}. Each control thus manages its own lifecycle, analogous to
 * {@code child.write(context, out)} in traditional controls.
 * </p>
 */
public class ReactControl implements HTMLFragment, IReactControl, ScriptingControl {

	/**
	 * Attribute of the mount point written by {@link #write(TagWriter)}, naming the ID of the
	 * control whose {@code React} root the element takes.
	 *
	 * <p>
	 * The mount point does not carry the control ID as {@code id}: the ID belongs to the root element
	 * the client component renders, so that it is unique in the document.
	 * </p>
	 */
	public static final String MOUNT_ATTRIBUTE = "data-react-mount";

	/**
	 * Key under which the {@link #diagnostics() diagnostic observations} appear in the
	 * {@link #scriptingScalarState() headless projection}.
	 */
	public static final String DIAGNOSTICS = "diagnostics";

	/** Result of {@link #projected(Object)} for a value with nothing left. */
	private static final Object NO_VALUE = new Object();

	private static final ConcurrentHashMap<Class<?>, ReactCommandMap> COMMAND_MAPS = new ConcurrentHashMap<>();

	/**
	 * Whether the command that runs on the current thread was sent by the client that renders its
	 * control, see {@link #isClientDispatchRunning()}; <code>null</code> outside of every command.
	 */
	private static final ThreadLocal<Boolean> CLIENT_DISPATCH_RUNNING = new ThreadLocal<>();

	private final String _id;

	private final ReactContext _reactContext;

	private final Object _model;

	private final String _reactModule;

	private Map<String, Object> _reactState;

	/**
	 * The {@link #putDiagnostic(String, Object) diagnostic observations} about this control, or
	 * {@code null} while none were recorded.
	 *
	 * @see #diagnostics()
	 */
	private Map<String, Object> _diagnostics;

	/**
	 * The state properties holding controls this control renders but does not own, or {@code null}
	 * while it owns everything it renders.
	 *
	 * @see #borrowedState(String)
	 */
	private Set<String> _borrowedState;

	/**
	 * The {@link SSEUpdateQueue} of the window this control is built for, or {@code null} once the
	 * control is {@link #cleanupTree() disposed}.
	 *
	 * <p>
	 * The control is {@link SSEUpdateQueue#registerControl(ReactCommandTarget) registered} with this
	 * queue exactly while it is {@link #isAttached() attached}.
	 * </p>
	 *
	 * <p>
	 * Volatile, like {@link #_rendered} and {@link #_attached}: {@link #sendTransientStateAsync(String,
	 * Object)} reads them on any thread.
	 * </p>
	 */
	private volatile SSEUpdateQueue _sseQueue;

	/**
	 * The {@link RoutingParticipant}s contributing a URL segment for this control, beyond the control
	 * itself, or {@code null} while there are none.
	 *
	 * @see #addRouteParticipant(RoutingParticipant)
	 */
	private List<RoutingParticipant> _routeParticipants;

	/**
	 * The values {@link #anchorValue(String, Object) anchored} at this control by key, or
	 * {@code null} while there are none.
	 */
	private Map<String, Object> _anchoredValues;

	/**
	 * The source {@code .view.xml} path of the view whose root this control is, or {@code null}.
	 *
	 * @see #setViewSource(String)
	 */
	private String _viewSource;

	/**
	 * Whether this control has been rendered (written to HTML or serialized as a child). Before
	 * rendering, {@link #putState} writes directly to the pre-render state map. After rendering,
	 * it sends SSE patch events to the client.
	 */
	private volatile boolean _rendered;

	/** The number of the last {@link #requestFocus() focus request}. */
	private int _focusRequests;

	/**
	 * Whether this control is currently attached to the displayed UI tree.
	 */
	private volatile boolean _attached;

	/** See {@link #isDisplayPending()}. */
	private boolean _displayPending;

	/**
	 * Whether this control has been disposed via {@link #cleanupTree()}.
	 *
	 * <p>
	 * A disposed control may still be reached within the running interaction: the very handler
	 * that triggered the disposal can continue on a stale reference (e.g. a selection handler
	 * whose channel write replaced the presentation containing its own control). The client has
	 * already unmounted the control at that point, so trailing state updates are dropped instead
	 * of failing.
	 * </p>
	 */
	private boolean _disposed;

	private final List<Runnable> _attachListeners = new CopyOnWriteArrayList<>();

	private final List<Runnable> _detachListeners = new CopyOnWriteArrayList<>();

	/**
	 * Pending batch of state changes accumulated between {@link #beginUpdate()} and
	 * {@link #commitUpdate(Object)}. {@code null} when not batching. Also serves as the opaque
	 * token returned by {@link #beginUpdate()} for the outermost transaction.
	 */
	private Map<String, Object> _pendingPatch;

	/**
	 * Whether {@link #_pendingPatch} holds a value of {@link #sendTransientState(String, Object)},
	 * so that it must not be merged with other patches of this control.
	 */
	private boolean _pendingTransient;

	/**
	 * Whether the currently executing command was dispatched by the browser client (via
	 * {@link #executeClientCommand(String, Map)}), as opposed to programmatically (headless interface,
	 * script replay, server-side code).
	 */
	private boolean _clientDispatch;

	/**
	 * While {@code true}, {@link #putState(String, Object)} records state changes server-side
	 * without sending a patch event.
	 *
	 * @see #updateStateSilently(Runnable)
	 */
	private boolean _silentUpdates;

	/**
	 * Whether the state was changed without sending an event since the client last received the
	 * full state (render or state resend). Set by silent state writes; a programmatic command
	 * dispatch that leaves silent changes behind triggers a state resend, see
	 * {@link #executeCommand(String, Map)}.
	 */
	private boolean _silentChanges;

	/**
	 * Whether the full state was written into the output of another control since the running
	 * command began.
	 *
	 * <p>
	 * The client applies such a state in place of what it holds, including what the browser has
	 * anticipated of the running command. A silent change made afterwards is unknown to the client
	 * then, see {@link #executeCommand(String, Map)}.
	 * </p>
	 */
	private boolean _writtenDuringCommand;

	private List<Runnable> _cleanupActions;

	/**
	 * Creates a new {@link ReactControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The server-side model object.
	 * @param reactModule
	 *        The React module identifier to mount on the client (e.g. "TLTextInput").
	 */
	public ReactControl(ReactContext context, Object model, String reactModule) {
		_reactContext = context;
		_model = model;
		_reactModule = reactModule;
		_reactState = new HashMap<>();
		_id = context.allocateId();
		_sseQueue = context.getSSEQueue();
	}

	/**
	 * The <code>React</code> context.
	 */
	public ReactContext getReactContext() {
		return _reactContext;
	}

	/**
	 * The {@link ModelScope} the objects this control displays are observed on.
	 *
	 * <p>
	 * {@code null} where the control is displayed outside a browser window - a control built in
	 * a test, say - which observes no object changes. A control registering
	 * {@link ObservedObjects} hands this over as it is: an observation without a scope stays
	 * consistent and simply reports nothing.
	 * </p>
	 */
	protected final ModelScope modelScope() {
		ReactContext context = getReactContext();
		return context == null ? null : context.getModelScope();
	}

	/**
	 * Marks this control as the root of a view loaded from the given source file. The path is
	 * emitted as a {@code data-view-source} DOM attribute so the client "select view" picker can map
	 * a clicked area to its source {@code .view.xml}.
	 *
	 * @param viewSource
	 *        The full view path (e.g. {@code /WEB-INF/views/app.view.xml}), or {@code null}.
	 */
	public void setViewSource(String viewSource) {
		_viewSource = viewSource;
	}

	/**
	 * The source file of the view whose root this control is.
	 *
	 * @return The full view path, or {@code null} if this control is no view root.
	 * @see #setViewSource(String)
	 */
	public String getViewSource() {
		return _viewSource;
	}

	@Override
	public String getID() {
		return _id;
	}

	/**
	 * The server-side model object.
	 */
	public Object getModel() {
		return _model;
	}

	/**
	 * The React module identifier.
	 */
	public String getReactModule() {
		return _reactModule;
	}

	/**
	 * Returns the value of a single state key.
	 *
	 * @param key
	 *        The state key.
	 * @return The current value, or {@code null} if the key is not set.
	 */
	protected Object getState(String key) {
		return _reactState.get(key);
	}

	/**
	 * The current {@link SSEUpdateQueue}, or {@code null} if cleaned up.
	 */
	protected SSEUpdateQueue getSSEQueue() {
		return _sseQueue;
	}

	/**
	 * Whether this control still holds the {@link SSEUpdateQueue} of its window, i.e. has not been
	 * {@link #cleanupTree() disposed}.
	 *
	 * <p>
	 * Subclasses use this to decide whether state changes should produce a patch event or just
	 * update the pre-render state map.
	 * </p>
	 */
	protected boolean isSSEAttached() {
		return _sseQueue != null;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Command handlers may record state changes silently on the assumption that the browser
	 * already shows them (see {@link #updateStateSilently(Runnable)}). That assumption only holds
	 * for {@link #executeClientCommand(String, Map) client dispatch}; here — where the browser has
	 * anticipated nothing — any silent changes the handler leaves behind are corrected by resending
	 * this control's full state after the command. Handlers therefore need no dispatch-origin
	 * logic of their own.
	 * </p>
	 *
	 * <p>
	 * The same correction is made on a client dispatch where the state of this control was written as
	 * part of another control before the silent change: a switch opening the area beside it, for
	 * instance, makes the container of both send its children with the value the switch had before the
	 * command.
	 * </p>
	 */
	@Override
	public DataObject executeCommand(String commandName, Map<String, Object> arguments) {
		ReactCommandMap commandMap = COMMAND_MAPS.computeIfAbsent(getClass(), ReactCommandMap::forClass);
		ReactCommandInvoker invoker = commandMap.get(commandName);
		if (invoker == null) {
			throw new IllegalArgumentException(
				"No @ReactCommandHandler(\"" + commandName + "\") on " + getClass().getName());
		}
		DataObject reply;
		Boolean outer = CLIENT_DISPATCH_RUNNING.get();
		CLIENT_DISPATCH_RUNNING.set(Boolean.valueOf(_clientDispatch));
		boolean writtenBefore = _writtenDuringCommand;
		_writtenDuringCommand = false;
		try {
			reply = invoker.invoke(this, _reactContext, arguments);
		} finally {
			if (outer == null) {
				CLIENT_DISPATCH_RUNNING.remove();
			} else {
				CLIENT_DISPATCH_RUNNING.set(outer);
			}
			if ((!_clientDispatch || _writtenDuringCommand) && _silentChanges && _rendered && isSSEAttached()) {
				sendCurrentState();
			}
			_writtenDuringCommand |= writtenBefore;
		}
		return reply;
	}

	@Override
	public final DataObject executeClientCommand(String commandName, Map<String, Object> arguments) {
		boolean before = _clientDispatch;
		_clientDispatch = true;
		try {
			return executeCommand(commandName, arguments);
		} finally {
			_clientDispatch = before;
		}
	}

	/**
	 * Sends this control's complete current state to the client, superseding any state the client
	 * holds.
	 */
	private void sendCurrentState() {
		_silentChanges = false;
		if (!receivesUpdates()) {
			return;
		}
		requireSSEQueue().enqueueState(this);
	}

	@Override
	public Set<String> commandNames() {
		return COMMAND_MAPS.computeIfAbsent(getClass(), ReactCommandMap::forClass).commandIds();
	}

	@Override
	public boolean scriptingTransparent() {
		return false;
	}

	@Override
	public String scriptingName() {
		return null;
	}

	@Override
	public String scriptingRole() {
		return null;
	}

	@Override
	public String scriptingChildSlot(ReactControl child) {
		return null;
	}

	@Override
	public List<ReactControl> scriptingChildren() {
		return visibleChildren();
	}

	@Override
	public List<ScriptingItem> scriptingItems() {
		return List.of();
	}

	@Override
	public boolean scriptingVisible() {
		return !isHidden();
	}

	@Override
	public ExecutableState scriptingCommandState(String command) {
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * Whether the command running on this control was sent by the client rendering it, see
	 * {@link #executeClientCommand(String, Map)}.
	 *
	 * <p>
	 * A client may send a command its display no longer offers, because it lags behind the server
	 * (a field flushing its input on blur while the same interaction already left edit mode). A
	 * handler drops such a command silently on a client dispatch, but refuses it on a headless one
	 * - a script replay or an agent -, which acts on the current state.
	 * </p>
	 */
	protected final boolean isClientDispatch() {
		return _clientDispatch;
	}

	/**
	 * Whether the command that runs on the current thread was sent by the client that renders its
	 * control, as {@link #isClientDispatch()} tells that control.
	 *
	 * <p>
	 * For code that runs inside a command but is no control itself, e.g. a view action behind a
	 * button, and that must act only on a gesture of the person in the browser, never for a script
	 * replay or an agent operating the page. A command that a client command runs on another control
	 * by code counts as not sent by the client.
	 * </p>
	 *
	 * @return <code>false</code> outside of every command.
	 */
	public static boolean isClientDispatchRunning() {
		return Boolean.TRUE.equals(CLIENT_DISPATCH_RUNNING.get());
	}

	/**
	 * The {@link #childControls() children this control renders}, in an order that is stable across
	 * calls.
	 *
	 * <p>
	 * Every projection of the display that has to be reproducible builds on this order: the
	 * {@link #scriptingChildren() scripting projection} of a control tree, and the composition of the
	 * URL from the {@link com.top_logic.layout.react.routing.RoutingParticipant participants} the
	 * display contains.
	 * </p>
	 *
	 * @implNote Walks the state map the same way {@link #writeJsonValue} serializes it, but stops at
	 *           each embedded control rather than descending into it. Entries are visited in
	 *           state-key order, because the backing map is unordered.
	 */
	public final List<ReactControl> displayedChildren() {
		List<ReactControl> result = new ArrayList<>();
		_reactState.entrySet().stream()
			.sorted(Map.Entry.comparingByKey())
			.forEach(entry -> collectChildControls(entry.getValue(), result));
		return result;
	}

	/**
	 * The {@link #displayedChildren() displayed children} the user sees.
	 *
	 * <p>
	 * By default all of them: a control renders what it shows. A container that renders children it
	 * hides - a tile stack keeping the frames the active one covers, so that they keep their state -
	 * narrows this to the ones shown, because what the user does not see is not part of the address
	 * of the page: the URL is composed from the
	 * {@link com.top_logic.layout.react.routing.RoutingParticipant participants} below the visible
	 * children only, and only those take up a route of a URL that is adopted.
	 * </p>
	 *
	 * <p>
	 * A control that covers or uncovers a child without detaching or attaching it calls
	 * {@link #visibleChildrenChanged()}.
	 * </p>
	 */
	public List<ReactControl> visibleChildren() {
		return displayedChildren();
	}

	/**
	 * Brings the address of the page in line with the {@link #visibleChildren() visible children},
	 * after a child that stays attached was covered or uncovered.
	 *
	 * @see RouteManager#displayedParticipantsChanged()
	 */
	protected final void visibleChildrenChanged() {
		if (!isAttached()) {
			// Reported when the participants register.
			return;
		}
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null) {
			routeManager.displayedParticipantsChanged();
		}
	}

	/**
	 * Whether the content of this control lies outside the page the URL of the window addresses.
	 *
	 * <p>
	 * The URL names what the page displays. Content shown on top of the page without being part of
	 * it - the modal dialogs of a dialog manager - has no address: no
	 * {@link com.top_logic.layout.react.routing.RoutingParticipant participant} inside it registers
	 * with the {@link RouteManager}, contributes to the URL or the title of the page, or takes up a
	 * route of a URL that is adopted. Such a participant still works for its own display - a tab bar
	 * in a dialog switches its tabs - but what it shows is no address of the page.
	 * </p>
	 *
	 * @return By default {@code false}: a control displays its content as part of the page.
	 */
	public boolean isContentOutsidePage() {
		return false;
	}

	/**
	 * The controls this control renders, i.e. the ones embedded in its state.
	 *
	 * <p>
	 * A control reaches the client only by being serialized as part of some control's state, so the
	 * controls found here are exactly the children this control displays. This is the notion the
	 * lifecycle propagation ({@link #propagateAttach()}, {@link #propagateDetach()}) works on, so a
	 * container does not have to enumerate its children a second time.
	 * </p>
	 *
	 * @implNote Unordered, because attaching and detaching a set of children does not depend on their
	 *           order. {@link #scriptingChildren()} sorts, because the scripting projection reports a
	 *           child list that must be stable across calls.
	 */
	protected final List<ReactControl> childControls() {
		List<ReactControl> result = new ArrayList<>();
		collectChildControls(_reactState, result);
		return result;
	}

	/**
	 * The controls this control owns, i.e. the {@link #childControls() ones it renders} without the
	 * ones it only {@link #borrowedState(String) borrows}.
	 *
	 * <p>
	 * Rendering a control and owning it are different relations: displaying it is what the
	 * {@link #propagateAttach() lifecycle} follows, having built it is what
	 * {@link #cleanupChildren() disposal} follows. They coincide for every container that renders what
	 * it built, and part ways where a control displays something another one created.
	 * </p>
	 */
	protected final List<ReactControl> ownedChildControls() {
		List<ReactControl> result = new ArrayList<>();
		for (Map.Entry<String, Object> entry : _reactState.entrySet()) {
			if (_borrowedState == null || !_borrowedState.contains(entry.getKey())) {
				collectChildControls(entry.getValue(), result);
			}
		}
		return result;
	}

	/**
	 * Declares that the given state property holds controls this control renders but does not own.
	 *
	 * <p>
	 * Such a control is displayed here while another one is responsible for creating and disposing it -
	 * the routed contributions of a {@code <slot>} placeholder are the canonical case. Declaring the
	 * property keeps it out of {@link #cleanupChildren() disposal} while the
	 * {@link #propagateAttach() lifecycle} still reaches it, because a borrowed control is displayed
	 * exactly as long as the borrower displays it.
	 * </p>
	 *
	 * @param name
	 *        The state property name, as passed to {@link #putState(String, Object)}.
	 */
	protected final void borrowedState(String name) {
		if (_borrowedState == null) {
			_borrowedState = new HashSet<>();
		}
		_borrowedState.add(name);
	}

	private static void collectChildControls(Object value, List<ReactControl> out) {
		if (value instanceof ReactControl child) {
			out.add(child);
		} else if (value instanceof Map<?, ?> map) {
			for (Object element : map.values()) {
				collectChildControls(element, out);
			}
		} else if (value instanceof Iterable<?> elements) {
			for (Object element : elements) {
				collectChildControls(element, out);
			}
		}
	}

	@Override
	public final Map<String, Object> scriptingScalarState() {
		return scriptingScalarState(ProjectionMode.KEY);
	}

	@Override
	public Map<String, Object> scriptingScalarState(ProjectionMode mode) {
		Set<String> presentation = scriptingPresentationKeys();
		Map<String, Object> result = new LinkedHashMap<>();
		_reactState.entrySet().stream()
			.sorted(Map.Entry.comparingByKey())
			.forEach(entry -> {
				Object value = entry.getValue();
				if (value == null) {
					// No information for an agent.
					return;
				}
				if (presentation.contains(entry.getKey())) {
					// Rendering-only (e.g. padding, variant, css class).
					return;
				}
				// Child controls are projected as separate addressable nodes; the rest of the
				// value stays, without the objects the user may not see.
				Object scalar = projected(value);
				if (scalar == NO_VALUE) {
					return;
				}
				result.put(entry.getKey(), scalar);
			});
		if (_diagnostics != null && !_diagnostics.isEmpty()) {
			result.put(DIAGNOSTICS, diagnostics());
		}
		return result;
	}

	/**
	 * Records a diagnostic observation about this control, or drops the one recorded under the given
	 * key.
	 *
	 * <p>
	 * A diagnostic explains how the displayed state came about where the display itself cannot say
	 * so - how many rows a table dropped because the user may not read them, for instance. It is
	 * information for whoever inspects the UI, not for whoever uses it, and therefore stays on the
	 * server: it enters the {@link #scriptingScalarState() headless projection} under
	 * {@link #DIAGNOSTICS} (so the inspector shows it and an assertion can capture it) and never the
	 * state sent to the browser.
	 * </p>
	 *
	 * @param key
	 *        The name of the observation, declared as a constant by whoever records it.
	 * @param value
	 *        The observation as plain data - a {@link String}, {@link Number}, {@link Boolean},
	 *        {@link List} or {@link Map} of such values, so that it serializes as JSON like any
	 *        projected state. {@code null} removes the entry recorded under {@code key}.
	 */
	public void putDiagnostic(String key, Object value) {
		if (value == null) {
			if (_diagnostics != null) {
				_diagnostics.remove(key);
			}
			return;
		}
		if (_diagnostics == null) {
			_diagnostics = new LinkedHashMap<>();
		}
		_diagnostics.put(key, value);
	}

	/**
	 * The observations {@link #putDiagnostic(String, Object) recorded} about this control, in the
	 * order they were first recorded.
	 *
	 * @return An unmodifiable view; empty when nothing was recorded.
	 */
	public Map<String, Object> diagnostics() {
		return _diagnostics == null ? Map.of() : Collections.unmodifiableMap(_diagnostics);
	}

	/**
	 * The names of state keys this control sets for rendering only, which the headless interface
	 * projection omits from {@link #scriptingScalarState()}.
	 *
	 * <p>
	 * Presentation properties (padding, variant, size, css class, …) carry no task-level meaning for
	 * an agent and only bloat the observation. A control declares its own such keys here; the
	 * projection stays generic and never enumerates keys per control type. {@code null}-valued entries
	 * are dropped automatically and need not be listed.
	 * </p>
	 *
	 * @return The rendering-only state keys; the {@link #setCssClass(String) CSS class} and the
	 *         {@link #requestFocus() focus request} every control carries.
	 */
	protected Set<String> scriptingPresentationKeys() {
		return Set.of(ControlState.CSS_CLASS__PROP, ControlState.FOCUS__PROP);
	}

	/**
	 * The {@link #scriptingPresentationKeys() presentation keys} of a control that declares some of
	 * its own: the keys it inherits together with the given ones.
	 *
	 * @param inherited
	 *        The keys of the super class, i.e. {@code super.scriptingPresentationKeys()}.
	 * @param own
	 *        The keys the control renders with beyond those.
	 */
	protected static Set<String> presentationKeys(Set<String> inherited, String... own) {
		Set<String> result = new LinkedHashSet<>(inherited);
		Collections.addAll(result, own);
		return Collections.unmodifiableSet(result);
	}

	/**
	 * The names of commands this control handles that are UI chrome rather than meaningful agent
	 * actions (e.g. {@code toggleCollapse}), and which the headless
	 * projection omits from a node's advertised actions.
	 *
	 * <p>
	 * Like {@link #scriptingPresentationKeys()}, each control declares its own; the projector subtracts
	 * these from the {@link #commandNames() command set} without switching on control types.
	 * </p>
	 *
	 * @return The chrome command names; empty by default.
	 */
	protected Set<String> scriptingHiddenCommands() {
		return Set.of();
	}

	/**
	 * Commands the script recorder must not capture because they are incidental UI adjustments
	 * (scrolling, column resizing) or chrome, not meaningful user intent worth replaying.
	 *
	 * <p>
	 * Defaults to the {@link #scriptingHiddenCommands() chrome commands} — what is not advertised to an
	 * agent is also not recorded. A control with transient view-only commands adds them (typically
	 * unioning with {@code super.nonRecordableCommands()}).
	 * </p>
	 *
	 * @return The non-recordable command names.
	 */
	public Set<String> nonRecordableCommands() {
		return effectiveChromeCommands();
	}

	/**
	 * The commands omitted from the agent action space and never recorded: the union of the
	 * {@link ReactCommandHandler#technical() technical}-flagged commands (co-located on the handler) and the
	 * manually declared {@link #scriptingHiddenCommands() chrome commands}.
	 */
	private Set<String> effectiveChromeCommands() {
		Set<String> technical = COMMAND_MAPS.computeIfAbsent(getClass(), ReactCommandMap::forClass).technicalCommands();
		Set<String> manual = scriptingHiddenCommands();
		if (technical.isEmpty()) {
			return manual;
		}
		if (manual.isEmpty()) {
			return technical;
		}
		Set<String> result = new LinkedHashSet<>(technical);
		result.addAll(manual);
		return result;
	}

	/**
	 * Whether the script recorder should capture the given command on this control.
	 *
	 * @param command
	 *        The dispatched command id.
	 * @return {@code false} for {@link #nonRecordableCommands() view-only/chrome} commands.
	 */
	public boolean isRecordable(String command) {
		return !nonRecordableCommands().contains(command);
	}

	@Override
	public Set<String> scriptingCommands() {
		Set<String> hidden = effectiveChromeCommands();
		if (hidden.isEmpty()) {
			return commandNames();
		}
		Set<String> result = new LinkedHashSet<>(commandNames());
		result.removeAll(hidden);
		return result;
	}

	@Override
	public ReactParam[] scriptingCommandParams(String command) {
		return COMMAND_MAPS.computeIfAbsent(getClass(), ReactCommandMap::forClass).paramsFor(command);
	}

	@Override
	public ConfigurationDescriptor scriptingCommandArgsType(String command) {
		return COMMAND_MAPS.computeIfAbsent(getClass(), ReactCommandMap::forClass).argTypeFor(command);
	}

	/**
	 * Binds the (client JSON) command arguments into a {@link ConfigurationItem} of the given
	 * descriptor, by re-serializing the map and reading it through {@link JsonConfigurationReader} so
	 * binding is by the JSON property names the schema advertises.
	 *
	 * @param descriptor
	 *        The target argument descriptor.
	 * @param arguments
	 *        The raw client arguments (may be {@code null}).
	 * @return The bound configuration item.
	 */
	static ConfigurationItem bindArguments(ConfigurationDescriptor descriptor, Map<String, Object> arguments)
			throws ConfigurationException {
		String json = JSON.toString(arguments != null ? arguments : Map.of());
		DefaultInstantiationContext context = new DefaultInstantiationContext(ReactControl.class);
		JsonConfigurationReader reader = new JsonConfigurationReader(context, descriptor);
		reader.setSource(CharacterContents.newContent(json));
		ConfigurationItem result = reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The default offers none, so the arguments of the commands are recorded as they are dispatched
	 * and the projection identifies the displayed objects by their keys.
	 * </p>
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return null;
	}

	/**
	 * Translates a just-dispatched command into the form the script recorder should capture.
	 *
	 * <p>
	 * The default records the command and arguments verbatim, as the {@link #commandItem(String, Map)
	 * typed item}. A control whose live arguments are session-bound — e.g. a select that sends
	 * allocated option ids — overrides this to emit a replay-stable form (business keys instead of
	 * ids, possibly a different command), so a recorded step resolves in a later session. Called
	 * before the command runs, with the same arguments.
	 * </p>
	 *
	 * <p>
	 * Object ids in properties marked
	 * {@link com.top_logic.layout.react.control.identity.DisplayedObjectId} need no override: the
	 * recorder replaces them by keys through the {@link #objectIdentities() object identities} of
	 * the control, in whatever command this method returns.
	 * </p>
	 *
	 * @param command
	 *        The dispatched command id.
	 * @param arguments
	 *        The dispatched arguments.
	 * @return The command to record.
	 */
	public RecordedCommand recordCommand(String command, Map<String, Object> arguments) {
		return new RecordedCommand(commandItem(command, arguments));
	}

	/**
	 * The typed {@link ReactCommand} item representing a dispatch of the given command on this
	 * control: the arguments bound into the command's {@link #scriptingCommandArgsType(String) argument
	 * interface} (a bare {@link ReactCommand} for argument-less commands), with the {@link
	 * ReactCommand#getName() command name} set.
	 *
	 * @param command
	 *        The command id.
	 * @param arguments
	 *        The dispatched arguments (may be {@code null}).
	 * @return The command item, without an {@link ReactCommand#getAddress() address} (the recording
	 *         servlet fills it in).
	 */
	public final ReactCommand commandItem(String command, Map<String, Object> arguments) {
		ConfigurationDescriptor argType = scriptingCommandArgsType(command);
		ReactCommand item;
		if (argType != null) {
			try {
				item = (ReactCommand) bindArguments(argType, arguments);
			} catch (ConfigurationException ex) {
				throw new IllegalArgumentException("Arguments of command '" + command + "' on "
					+ getClass().getName() + " do not bind to "
					+ argType.getConfigurationInterface().getName() + ".", ex);
			}
		} else {
			item = TypedConfiguration.newConfigItem(ReactCommand.class);
		}
		item.setName(command);
		return item;
	}

	/**
	 * The given state value as the {@link #scriptingScalarState() headless projection} shows it:
	 * without the child controls it holds, and with the {@link #visible(Object) placeholder} in place
	 * of each object the current user may not discover.
	 *
	 * <p>
	 * A control is left out of the map or list holding it, at any depth, and the rest of that map or
	 * list stays. A map or list that held only controls is left out as a whole, as is a control
	 * itself.
	 * </p>
	 *
	 * <p>
	 * A {@link #isHiddenEntry(Object) hidden entry} of a list is left out as well: the client is told
	 * of a hidden tab, section or sidebar item, the user does not see it.
	 * </p>
	 *
	 * @return The value itself where it holds neither, a copy otherwise;
	 *         {@link #NO_VALUE} for a value with nothing left.
	 */
	private static Object projected(Object value) {
		if (value instanceof ReactControl) {
			return NO_VALUE;
		}
		if (value instanceof Map<?, ?> map) {
			if (!isProjectedDifferently(map)) {
				return map;
			}
			Map<Object, Object> result = new LinkedHashMap<>();
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				Object element = projected(entry.getValue());
				if (element != NO_VALUE) {
					result.put(entry.getKey(), element);
				}
			}
			return result.isEmpty() ? NO_VALUE : result;
		}
		if (value instanceof Iterable<?> elements) {
			if (!isProjectedDifferently(elements)) {
				return elements;
			}
			List<Object> result = new ArrayList<>();
			for (Object element : elements) {
				if (isHiddenEntry(element)) {
					continue;
				}
				Object scalar = projected(element);
				if (scalar != NO_VALUE) {
					result.add(scalar);
				}
			}
			return result.isEmpty() ? NO_VALUE : result;
		}
		return visible(value);
	}

	/**
	 * Whether the given element of a list describes an entry the control does not show: a tab, a
	 * section or an item marked {@link ControlState#HIDDEN__PROP hidden}.
	 */
	private static boolean isHiddenEntry(Object element) {
		return element instanceof Map<?, ?> entry && Boolean.TRUE.equals(entry.get(ControlState.HIDDEN__PROP));
	}

	/**
	 * The given single value, the {@link MaskedValues#placeholder()} for an object the current user
	 * may not discover, see {@link DiscoverRight#isMasked(Object)}.
	 */
	private static Object visible(Object value) {
		return DiscoverRight.isMasked(value) ? MaskedValues.placeholder() : value;
	}

	/**
	 * Whether {@link #projected(Object)} answers anything else than the given value.
	 */
	private static boolean isProjectedDifferently(Object value) {
		if (value instanceof ReactControl || DiscoverRight.isMasked(value)) {
			return true;
		}
		if (value instanceof Map<?, ?> map) {
			for (Object element : map.values()) {
				if (isProjectedDifferently(element)) {
					return true;
				}
			}
			return false;
		}
		if (value instanceof Iterable<?> elements) {
			for (Object element : elements) {
				if (isHiddenEntry(element) || isProjectedDifferently(element)) {
					return true;
				}
			}
			return false;
		}
		return false;
	}

	@Override
	public void write(DisplayContext context, TagWriter out) throws IOException {
		write(out);
	}

	@Override
	public void write(TagWriter out) throws IOException {
		boolean silentBefore = _silentUpdates;
		// State written while producing the rendered output (e.g. lazily created children in an
		// onBeforeWrite hook) reaches the client as part of that output — no events for it.
		_silentUpdates = true;
		try {
			attachOnRender();
			onBeforeWrite();
			_rendered = true;
			// The full state is serialized below; nothing is pending on the client side anymore.
			_silentChanges = false;
			String stateJson = toJsonString(_reactContext, _reactState);

			out.beginBeginTag(HTMLConstants.DIV);
			writeMountAttribute(out);
			writeControlClasses(out);
			out.writeAttribute("data-react-module", _reactModule);
			out.writeAttribute("data-react-state", stateJson);
			out.writeAttribute("data-window-name", _reactContext.getWindowName());
			out.writeAttribute("data-context-path", _reactContext.getContextPath());
			if (_viewSource != null) {
				out.writeAttribute("data-view-source", _viewSource);
			}
			out.endBeginTag();
			out.endTag(HTMLConstants.DIV);
		} finally {
			_silentUpdates = silentBefore;
			onAfterWrite();
		}
	}

	/**
	 * Creates the content this control displays, where it creates it lazily and has not done so yet.
	 *
	 * <p>
	 * A container that creates its content no earlier than when it is written implements this and
	 * calls it from {@link #onBeforeWrite()}. The {@link RouteManager} needs the content before: a URL
	 * is read in display order, and what the content displays stands in front of whatever follows
	 * the container, see {@link RouteManager#setContentCreator(java.util.function.Predicate)}.
	 * </p>
	 *
	 * @return Whether the display of this control has changed.
	 */
	public boolean createDisplayedContent() {
		return false;
	}

	/**
	 * Hook called before the control is rendered.
	 *
	 * <p>
	 * Subclasses override to prepare what the rendering needs, e.g. to lazily create the child that
	 * is about to be serialized or to rebuild a state cache. Scoped resources installed here can be
	 * cleaned up in {@link #onAfterWrite()}.
	 * </p>
	 *
	 * <p>
	 * Not the place to register model listeners: rendering happens whenever the client needs the
	 * state again, while listeners belong to the span in which the control is displayed - see
	 * {@link #addAttachListener(Runnable)} and {@link #addDetachListener(Runnable)}.
	 * </p>
	 *
	 * @see #onAfterWrite()
	 */
	protected void onBeforeWrite() {
		// Default: nothing to prepare.
	}

	/**
	 * Hook called after the control and all its children have been rendered.
	 *
	 * <p>
	 * Guaranteed to run even if rendering throws (called from a {@code finally} block). Subclasses
	 * override to restore scoped resources modified in {@link #onBeforeWrite()}.
	 * </p>
	 *
	 * @see #onBeforeWrite()
	 */
	protected void onAfterWrite() {
		// Default: no-op.
	}

	/**
	 * Called when this control is removed from its SSE queue.
	 *
	 * <p>
	 * Subclasses override to release model listeners or other resources.
	 * </p>
	 */
	protected void onCleanup() {
		// Default: no-op. Subclasses override.
	}

	/**
	 * Registers an action to run when this control is cleaned up.
	 *
	 * <p>
	 * Use this to register external resource cleanup (e.g. detaching a model from a channel) that
	 * cannot be handled by a subclass override of {@link #onCleanup()}.
	 * </p>
	 *
	 * @param action
	 *        The cleanup action to register.
	 */
	public void addCleanupAction(Runnable action) {
		if (_cleanupActions == null) {
			_cleanupActions = new ArrayList<>();
		}
		_cleanupActions.add(action);
	}

	/**
	 * Writes the control ID as {@link #MOUNT_ATTRIBUTE} of the mount point.
	 */
	protected void writeMountAttribute(TagWriter out) throws IOException {
		out.writeAttribute(MOUNT_ATTRIBUTE, _id);
	}

	/**
	 * Writes CSS classes for this control.
	 */
	protected void writeControlClasses(TagWriter out) throws IOException {
		out.beginCssClasses();
		out.append("is-control");
		out.endCssClasses();
	}

	/**
	 * Sets whether this control is hidden on the client.
	 *
	 * <p>
	 * When hidden, the mount-point element gets {@code display:none} applied by the bridge,
	 * preserving the React component tree and its local state.
	 * </p>
	 *
	 * @param hidden
	 *        {@code true} to hide, {@code false} to show.
	 */
	public void setHidden(boolean hidden) {
		putStateIfChanged(ControlState.HIDDEN__PROP, Boolean.valueOf(hidden));
	}

	/**
	 * Whether this control is currently {@link #setHidden(boolean) hidden} on the client.
	 *
	 * <p>
	 * A hidden control keeps its React component tree - it is only styled away - so it stays
	 * mounted, stays registered with the update queue, and its commands stay addressable. A
	 * command handler that must not run on a control the user was never offered therefore has to
	 * ask this rather than rely on the client not sending anything.
	 * </p>
	 */
	public boolean isHidden() {
		return Boolean.TRUE.equals(getState(ControlState.HIDDEN__PROP));
	}

	/**
	 * Sets an additional CSS class the client puts on the root element of this control.
	 *
	 * <p>
	 * The class stands beside the classes the component brings itself, so a stylesheet of the
	 * application reaches a single control without overriding the styling of its kind.
	 * </p>
	 *
	 * @param cssClass
	 *        The CSS class, or {@code null} for none.
	 */
	public void setCssClass(String cssClass) {
		putState(ControlState.CSS_CLASS__PROP, cssClass);
	}

	/**
	 * The additional CSS class of this control, or {@code null} for none.
	 *
	 * @see #setCssClass(String)
	 */
	public String getCssClass() {
		return (String) getState(ControlState.CSS_CLASS__PROP);
	}

	/**
	 * Asks the client to move the keyboard focus into this control.
	 *
	 * <p>
	 * The client focuses the element the component marks as its focus target, otherwise the first
	 * form field of the control, otherwise its first focusable element. Every call is a request of
	 * its own: a second call focuses the control again, even if nothing changed in between. A
	 * control that is not displayed yet takes the focus as soon as the client shows it.
	 * </p>
	 *
	 * @see ControlState#getFocus()
	 */
	public void requestFocus() {
		putState(ControlState.FOCUS__PROP, Integer.valueOf(++_focusRequests));
	}

	/**
	 * Sets a single value in the React state.
	 *
	 * <p>
	 * If this control is rendered and displayed, a {@link PatchEvent} is sent to the client. Before
	 * rendering, the value simply becomes part of the initial render. Within
	 * {@link #updateStateSilently(Runnable)} — and during state serialization, where the written
	 * state reaches the client as part of the rendered output — the change is recorded without an
	 * event.
	 * </p>
	 *
	 * <p>
	 * A control that is not {@link #isAttached() displayed} records the value without an event as
	 * well: the client shows no component the event could address, and the value reaches it with the
	 * full state the control is serialized with when it becomes displayed again. See
	 * {@link #receivesUpdates()}.
	 * </p>
	 *
	 * <p>
	 * A value is a JSON value: <code>null</code>, a {@link String}, a {@link Number}, a
	 * {@link Boolean}, a {@link Map} with string keys or an {@link Iterable} of such values, a
	 * {@link ReactControl} (sent as a child control), or a msgbuf {@link DataObject}, which is sent
	 * as its own JSON serialization.
	 * </p>
	 *
	 * @param key
	 *        The state key.
	 * @param value
	 *        The state value.
	 */
	protected void putState(String key, Object value) {
		Object former = _reactState.put(key, value);
		if (_rendered && _sseQueue != null && isReplaced(former, value)) {
			_sseQueue.stateChanged(getID(), key);
		}
		if (_silentUpdates) {
			_silentChanges = true;
			return;
		}
		if (_rendered) {
			if (_pendingPatch != null) {
				_pendingPatch.put(key, value);
			} else {
				sendPatch(Collections.singletonMap(key, value), false);
			}
		}
	}

	/**
	 * Whether a value put into the state may be another one than the former. A collection may have been
	 * modified in place, and is too expensive to compare.
	 */
	private static boolean isReplaced(Object former, Object value) {
		boolean comparable = value == null || value instanceof String || value instanceof Number
			|| value instanceof Boolean;
		return !comparable || !Objects.equals(former, value);
	}

	/**
	 * Sets a single value in the React state like {@link #putState(String, Object)}, but sends
	 * nothing if the state already holds an equal value.
	 *
	 * <p>
	 * For a value the server alone decides, e.g. whether the control is hidden or which message a
	 * field shows: the client holds what the server sent last, so a value equal to it changes
	 * nothing there. A control that recomputes its whole display on a change - a field switching to
	 * edit mode - would otherwise make the client render it again for nothing.
	 * </p>
	 *
	 * <p>
	 * Not for a value the client changes itself, such as the value of an input: the client may hold
	 * another value than the server's state, and an equal value then is a correction the client
	 * needs. Nor for a value that changes without being set again, such as a list modified in place.
	 * </p>
	 *
	 * @param key
	 *        The state key.
	 * @param value
	 *        The state value.
	 */
	protected final void putStateIfChanged(String key, Object value) {
		if (_reactState.containsKey(key) && Objects.equals(_reactState.get(key), value)) {
			return;
		}
		putState(key, value);
	}

	/**
	 * Sends a value to the client in a state update, without making it part of the state.
	 *
	 * <p>
	 * For a value that describes a change rather than a state - an incremental patch of something
	 * the state holds as a whole: it is meaningful only to the client that holds what it changes,
	 * at the moment it receives it. Recorded in the state, every full state of the control sent
	 * later (the rendered output, the state sent when the client connects again) would carry the
	 * change once more, and the client would apply it to what already contains it.
	 * </p>
	 *
	 * <p>
	 * Like {@link #putState(String, Object)}, the value is sent as a {@link PatchEvent}, as part of a
	 * batch between {@link #beginUpdate()} and {@link #commitUpdate(Object)}. Nothing is sent
	 * where {@link #putState(String, Object)} sends no event: before the control is rendered, while
	 * it is not displayed, and while its state is written silently.
	 * </p>
	 *
	 * <p>
	 * The control keeps the changed whole in its state: a full state is sent whenever the client
	 * needs one - when the control is rendered, when the client connects again, when it polls after
	 * missing events - and the client replaces what it holds by it. A full state requested by the
	 * client is read outside of the control's own processing, so the control records the changed
	 * whole together with sending the change, e.g. with {@link #updateStateSilently(Runnable)}.
	 * </p>
	 *
	 * <p>
	 * Only for the thread processing the window's request; a producer on another thread uses
	 * {@link #sendTransientStateAsync(String, Object)}.
	 * </p>
	 *
	 * @param key
	 *        The state key the client reads the value from.
	 * @param value
	 *        The value to send.
	 */
	protected void sendTransientState(String key, Object value) {
		if (_silentUpdates || !_rendered) {
			return;
		}
		if (_pendingPatch != null) {
			_pendingPatch.put(key, value);
			_pendingTransient = true;
		} else {
			sendPatch(Collections.singletonMap(key, value), true);
		}
	}

	/**
	 * Sends a value to the client in a state update of its own, from any thread, without making it
	 * part of the state.
	 *
	 * <p>
	 * For a control that shows what happens elsewhere while it happens - a process running on a
	 * thread of its own reports its progress, say: the producer hands each change to the control
	 * directly, without a request of the window. The value is a change like one of
	 * {@link #sendTransientState(String, Object)}, and the same rules apply to it: the client applies
	 * it to what it holds, and every full state of the control the client gets later must contain
	 * it.
	 * </p>
	 *
	 * <p>
	 * Unlike {@link #sendTransientState(String, Object)}, the value is never part of a batch: each
	 * call is one {@link PatchEvent}, enqueued with
	 * {@link SSEUpdateQueue#enqueueSeparately(PatchEvent)}, so neither another patch of the control
	 * is merged into it, nor it into another one. Called
	 * outside an interaction, it is written to the client at once. The client reads it from the
	 * patches of the control as they arrive (the bridge's {@code subscribe}), because the state a
	 * component renders merges the patches the client receives at once, and a value of one of them
	 * would be lost.
	 * </p>
	 *
	 * <p>
	 * Nothing is sent before the control is rendered and while it is not {@link #isAttached()
	 * displayed}: the client then holds no component the value could reach, and the full state it
	 * gets when the control is rendered again carries the change. The caller learns this from the
	 * result and keeps the value until it can be sent, or discards it. Silent updates
	 * ({@link #updateStateSilently(Runnable)}) of the window's own thread do not apply.
	 * </p>
	 *
	 * <p>
	 * The value must be plain data - strings, numbers, booleans, maps, lists, {@link DataObject}s:
	 * it is serialized on the calling thread, which need not belong to a session of the window.
	 * </p>
	 *
	 * @param key
	 *        The state key the client reads the value from.
	 * @param value
	 *        The value to send.
	 * @return Whether the value was enqueued for the client.
	 */
	protected final boolean sendTransientStateAsync(String key, Object value) {
		SSEUpdateQueue queue = _sseQueue;
		if (queue == null || !_rendered || !_attached) {
			return false;
		}
		queue.enqueueSeparately(PatchEvent.create()
			.setControlId(getID())
			.setPatch(toJsonString(_reactContext, Collections.singletonMap(key, value))));
		return true;
	}

	/**
	 * Runs the given state update without sending events: changes are recorded in the server-side
	 * state (so later renders and agent observations see them) but no patch event is sent.
	 *
	 * <p>
	 * Use this when the client already holds the resulting state because the change being
	 * processed originates from the client itself — e.g. to run the regular model-change reaction
	 * after applying a value the client sent. Echoing such state back would be redundant, and for
	 * an input being typed into harmful (a late echo overwrites newer keystrokes).
	 * </p>
	 *
	 * <p>
	 * The client-already-holds assumption is only valid for commands the browser itself
	 * dispatched. When the same handler runs programmatically (script replay, headless interface), the
	 * framework corrects the omission by resending the control's state after the command — see
	 * {@link #executeCommand(String, Map)}. Handlers need not distinguish the two cases.
	 * </p>
	 *
	 * @param update
	 *        The state update to run silently.
	 */
	protected final void updateStateSilently(Runnable update) {
		boolean before = _silentUpdates;
		_silentUpdates = true;
		try {
			update.run();
		} finally {
			_silentUpdates = before;
		}
	}

	/**
	 * Begins a batched state update.
	 *
	 * <p>
	 * All {@link #putState} calls between {@code beginUpdate()} and {@link #commitUpdate(Object)}
	 * are collected and sent as a single SSE {@link PatchEvent}. This avoids sending multiple
	 * events when several state properties need to change atomically.
	 * </p>
	 *
	 * <p>
	 * Calls may be nested: only the outermost {@code beginUpdate}/{@code commitUpdate} pair
	 * triggers the SSE event. Inner pairs are no-ops, so methods that batch internally can be
	 * called from within an outer batch without double-sending.
	 * </p>
	 *
	 * @return An opaque token that must be passed to {@link #commitUpdate(Object)}.
	 *
	 * @see #commitUpdate(Object)
	 */
	protected Object beginUpdate() {
		if (_pendingPatch != null) {
			// Nested: return null so commitUpdate knows this is an inner call.
			return null;
		}
		_pendingPatch = new HashMap<>();
		_pendingTransient = false;
		return _pendingPatch;
	}

	/**
	 * Commits a batched state update started by {@link #beginUpdate()}.
	 *
	 * <p>
	 * Sends all accumulated state changes as a single {@link PatchEvent} to the client. Only the
	 * outermost commit (matching the outermost {@link #beginUpdate()}) actually sends; inner
	 * commits are no-ops.
	 * </p>
	 *
	 * @param token
	 *        The token returned by the corresponding {@link #beginUpdate()} call.
	 *
	 * @see #beginUpdate()
	 */
	protected void commitUpdate(Object token) {
		if (token != _pendingPatch) {
			// Inner (nested) commit: nothing to do.
			return;
		}
		Map<String, Object> patch = _pendingPatch;
		_pendingPatch = null;
		if (!patch.isEmpty() && _rendered) {
			sendPatch(patch, _pendingTransient);
		}
	}

	/**
	 * Sends the given values to the client.
	 *
	 * @param transientValues
	 *        Whether the patch holds a value of {@link #sendTransientState(String, Object)}: it is
	 *        then not merged with other patches of this control, see
	 *        {@link SSEUpdateQueue#enqueueSeparately(PatchEvent)}.
	 */
	private void sendPatch(Map<String, Object> patch, boolean transientValues) {
		if (!receivesUpdates()) {
			return;
		}
		requireSSEQueue().enqueuePatch(this, patch, transientValues);
	}

	/**
	 * Whether a state update of this control reaches the client.
	 *
	 * <p>
	 * Only an {@link #isAttached() attached} control is displayed, and only for a displayed control
	 * does the client hold a mounted component that an update can address. A container renders its
	 * active content and {@link #detach() detaches} what it replaces, and a control that becomes
	 * displayed again is serialized with its full state (see {@link #writeAsChild(JsonWriter)}), so
	 * an update produced while detached is carried by that serialization. Sending it separately
	 * would address a control the client has unmounted.
	 * </p>
	 *
	 * <p>
	 * A {@link #cleanupTree() disposed} control is detached as well, which is what lets it tolerate
	 * the trailing updates a stale reference produces within the running interaction: the very
	 * handler that triggered the disposal can continue on its own control, and an observer
	 * notification iterating a listener snapshot may still deliver an event afterwards.
	 * </p>
	 */
	private boolean receivesUpdates() {
		return _attached;
	}

	private SSEUpdateQueue requireSSEQueue() {
		if (_sseQueue == null) {
			throw new IllegalStateException("No SSEUpdateQueue configured on this ReactControl.");
		}
		return _sseQueue;
	}

	/**
	 * Writes the <code>React</code> state to a JSON string.
	 */
	public final String stateAsJSON() {
		StringW buffer = new StringW();
		try {
			writeState(new JsonWriter(buffer));
		} catch (IOException ex) {
			throw new RuntimeException(ex);
		}
		return buffer.toString();
	}

	/**
	 * Writes the current values of the given entries of the <code>React</code> state to a JSON string.
	 *
	 * @param keys
	 *        The keys to write. A key the state does not hold is left out.
	 */
	public final String stateAsJSON(Collection<String> keys) {
		Map<String, Object> entries = new LinkedHashMap<>();
		for (String key : keys) {
			if (_reactState.containsKey(key)) {
				entries.put(key, _reactState.get(key));
			}
		}
		return toJsonString(_reactContext, entries);
	}

	/**
	 * Writes this control as a child descriptor to JSON.
	 *
	 * <p>
	 * Serializing the control {@link #attach() attaches} it, which
	 * makes it addressable by its ID before the client receives it. Apart from that, this method
	 * simply serializes the current state. Composite controls that create children
	 * lazily do so in an {@link #onBeforeWrite()} hook (e.g.
	 * {@link com.top_logic.layout.react.control.layout.ReactDeckPaneControl} creates its active
	 * child).
	 * </p>
	 *
	 * @param writer
	 *        The JSON writer to write to.
	 */
	protected final void writeAsChild(JsonWriter writer) throws IOException {
		boolean silentBefore = _silentUpdates;
		// State written while producing the rendered output (e.g. lazily created children in an
		// onBeforeWrite hook) reaches the client as part of that output — no events for it.
		_silentUpdates = true;
		try {
			attachOnRender();
			onBeforeWrite();
			_rendered = true;
			// The full state is serialized below; nothing is pending on the client side anymore.
			_silentChanges = false;
			_writtenDuringCommand = true;
			if (_sseQueue != null) {
				// A later patch must reach the client after the state written here.
				_sseQueue.fullStateWritten(getID());
			}
			writer.beginObject();
			writer.name(ChildControl.CONTROL_ID__PROP);
			writer.value(getID());
			writer.name(ChildControl.MODULE__PROP);
			writer.value(_reactModule);
			writer.name(ChildControl.STATE__PROP);
			writeState(writer);
			if (_viewSource != null) {
				// Carried in the child descriptor so the client (TLChild) can stamp
				// data-view-source onto this control's root element; the top-level write() path
				// emits the same attribute directly, but view-boundary controls are always
				// serialized here as nested children.
				writer.name(ChildControl.VIEW_SOURCE__PROP);
				writer.value(_viewSource);
			}
			writer.endObject();
		} finally {
			_silentUpdates = silentBefore;
		}
	}

	private void writeState(JsonWriter writer) throws IOException {
		writeJsonMap(_reactContext, writer, _reactState);
	}

	/**
	 * Whether this control is currently attached to the displayed UI tree.
	 *
	 * <p>
	 * A control is attached between calls to {@link #attach()} and {@link #detach()}. It is
	 * detached while it exists in memory but is not currently displayed (e.g. the inactive child
	 * of a one-of-N container like a sidebar, tab-bar or deck-pane). Final disposal is signaled
	 * separately by {@link #cleanupTree()}.
	 * </p>
	 */
	public final boolean isAttached() {
		return _attached;
	}

	/**
	 * Whether this control has been disposed by {@link #cleanupTree()}.
	 *
	 * <p>
	 * A disposed control is detached for good: it is never attached or registered with the
	 * {@link SSEUpdateQueue} of its window again.
	 * </p>
	 */
	public final boolean isDisposed() {
		return _disposed;
	}

	/**
	 * Attaches this control because it is about to be rendered.
	 *
	 * <p>
	 * Rendering a control is the proof that it is displayed: a control reaches the client only by
	 * being serialized, either into the page or into an SSE state update, and both go through
	 * {@link #write(TagWriter)} / {@link #writeAsChild(de.haumacher.msgbuf.json.JsonWriter)}.
	 * Attaching here therefore establishes "rendered implies attached" for every control, in every
	 * view - including those whose root nobody attaches explicitly - and makes an
	 * {@link #addAttachListener(Runnable) attach listener} the reliable place for setup a displayed
	 * control needs (registering model listeners, attaching command models).
	 * </p>
	 *
	 * <p>
	 * The reverse does not follow: not rendering a control is not an event, so a control that leaves
	 * the displayed tree is still detached explicitly by the container that drops it (see
	 * {@link #propagateDetach()}). Attaching is implicit, detaching stays explicit.
	 * </p>
	 *
	 * <p>
	 * A trailing render of a {@link #isDisposed() disposed} control does not resurrect its listeners:
	 * attaching it does nothing.
	 * </p>
	 */
	private void attachOnRender() {
		attach();
	}

	/**
	 * Marks this control as attached (part of the displayed tree) and fires
	 * {@link #addAttachListener(Runnable) attach listeners}.
	 *
	 * <p>
	 * An attached control is {@link SSEUpdateQueue#registerControl(ReactCommandTarget) registered}
	 * with the queue of its window, so that the client can address it by its ID. Registration happens
	 * first, before hooks, listeners and children run, so that everything set up while attaching can
	 * already be reached. The client only knows the IDs of controls it was sent, and serializing a
	 * control attaches it, so every control the client can address is registered.
	 * </p>
	 *
	 * <p>
	 * Idempotent: if already attached, this call is a no-op. Called automatically when the control is
	 * rendered (see {@link #attachOnRender()}); an explicit call is needed only to attach a control
	 * that becomes displayed without being rendered again.
	 * </p>
	 *
	 * <p>
	 * A {@link #isDisposed() disposed} control is not attached: the call is a no-op as well, so that a
	 * container may attach children one of which was disposed in the meantime.
	 * </p>
	 */
	public final void attach() {
		if (_attached || _disposed) {
			return;
		}
		_attached = true;
		_displayPending = true;
		SSEUpdateQueue queue = _sseQueue;
		if (queue != null) {
			queue.registerControl(this);
		}
		onAttach();
		for (Runnable l : _attachListeners) {
			l.run();
		}
		if (!_attached) {
			// A listener took this control from the display.
			return;
		}
		_displayPending = false;
		beforeContentDisplayed();
		propagateAttach();
	}

	/**
	 * Marks this control as detached (still in memory but not displayed) and fires
	 * {@link #addDetachListener(Runnable) detach listeners}.
	 *
	 * <p>
	 * A detached control is {@link SSEUpdateQueue#unregisterControl(ReactCommandTarget) unregistered}
	 * from the queue of its window, so the queue holds no reference to a subtree that left the display.
	 * A request the client sent before it unmounted the control no longer reaches it. Unregistering
	 * happens last, after children, hooks and listeners, symmetric to {@link #attach()}.
	 * </p>
	 *
	 * <p>
	 * Idempotent: if not attached, this call is a no-op.
	 * </p>
	 *
	 * <p>
	 * A child, hook or listener that fails keeps nothing else from being detached. The first failure
	 * is thrown when the whole tree is detached, with the others as suppressed exceptions, see
	 * {@link TeardownScope}. The control counts as detached afterwards in any case.
	 * </p>
	 */
	public final void detach() {
		if (!_attached) {
			return;
		}
		_displayPending = true;
		TeardownScope.run(() -> {
			TeardownScope.run(this::propagateDetach);
			_attached = false;
			TeardownScope.run(this::onDetach);
			for (Runnable l : _detachListeners) {
				TeardownScope.run(l);
			}
			SSEUpdateQueue queue = _sseQueue;
			if (queue != null) {
				queue.unregisterControl(this);
			}
		});
	}

	/**
	 * Anchors a {@link RoutingParticipant} at this control, so that it contributes its URL segment
	 * wherever this control is displayed.
	 *
	 * <p>
	 * A control that is a {@link RoutingParticipant} itself needs no anchor. Anchoring is for a
	 * participant that is not a control - a channel bound to a route parameter, for instance -
	 * and names the control whose position in the display the participant's segment follows.
	 * </p>
	 *
	 * @param participant
	 *        The participant to anchor at this control.
	 */
	public final void addRouteParticipant(RoutingParticipant participant) {
		if (_routeParticipants == null) {
			_routeParticipants = new ArrayList<>();
		}
		_routeParticipants.add(participant);
	}

	/**
	 * Removes a participant added by {@link #addRouteParticipant(RoutingParticipant)}.
	 *
	 * @param participant
	 *        The participant to remove.
	 */
	public final void removeRouteParticipant(RoutingParticipant participant) {
		if (_routeParticipants != null) {
			_routeParticipants.remove(participant);
		}
	}

	/**
	 * The participants {@link #addRouteParticipant(RoutingParticipant) anchored} at this control.
	 */
	public final List<RoutingParticipant> routeParticipants() {
		return _routeParticipants == null ? List.of() : _routeParticipants;
	}

	/**
	 * Anchors a value at this control, so that it describes what the user sees wherever this
	 * control is displayed.
	 *
	 * <p>
	 * A value anchored under a key is a property of the part of the display this control stands
	 * for - e.g. the help page describing a view, anchored at the control of the view. While the
	 * control is displayed, the value is found by a lookup over the visible display, see
	 * {@link VisibleTree#lookup(ReactControl, String)}: a value anchored at a control inside
	 * another one describes the more specific part of the display.
	 * </p>
	 *
	 * @param key
	 *        The key the value is looked up by.
	 * @param value
	 *        The value to anchor, {@code null} to remove the value anchored under the key.
	 */
	public final void anchorValue(String key, Object value) {
		if (value == null) {
			if (_anchoredValues != null) {
				_anchoredValues.remove(key);
			}
			return;
		}
		if (_anchoredValues == null) {
			_anchoredValues = new HashMap<>();
		}
		_anchoredValues.put(key, value);
	}

	/**
	 * The value {@link #anchorValue(String, Object) anchored} at this control under the given key.
	 *
	 * @param key
	 *        The key the value was anchored under.
	 * @return The value, {@code null} if none is anchored under the key.
	 */
	public final Object anchoredValue(String key) {
		return _anchoredValues == null ? null : _anchoredValues.get(key);
	}

	/**
	 * Whether this control waits for its next display: it has been displayed, but its page is covered
	 * by another one, or it is just being {@link #attach() attached} and the channels of its view may
	 * not have their current values yet.
	 *
	 * <p>
	 * What a control builds in this state is built over outdated values, and in vain if it is not
	 * displayed again before the next change. A control choosing its content by a changing value
	 * therefore builds nothing while this holds, and checks what it needs in
	 * {@link #beforeContentDisplayed()}.
	 * </p>
	 *
	 * <p>
	 * A control that has not been displayed at all does not wait: whoever reveals an object in a page
	 * that is not rendered yet finds the content showing it.
	 * </p>
	 */
	protected final boolean isDisplayPending() {
		return _displayPending;
	}

	/**
	 * Hook for subclasses to bring their content up to date each time this control is displayed,
	 * before the content is attached.
	 *
	 * <p>
	 * Called after {@link #onAttach()} and all {@link #addAttachListener(Runnable) attach listeners},
	 * and before {@link #propagateAttach()}. Only then, the channels of the view have their current
	 * values: where this control is the outermost one of a view, they get them in attach listeners of
	 * this control.
	 * </p>
	 *
	 * @see #isDisplayPending()
	 */
	protected void beforeContentDisplayed() {
		// Nothing to update by default.
	}

	/**
	 * Hook for subclasses to react to this control becoming attached (displayed).
	 *
	 * <p>
	 * Called after the attached flag is set but before attach listeners fire. If this control
	 * implements {@link RoutingParticipant}, it is automatically registered with the
	 * {@link RouteManager}.
	 * </p>
	 */
	protected void onAttach() {
		if (this instanceof RoutingParticipant rp) {
			RouteManager rm = _reactContext.getRouteManager();
			if (rm != null) {
				rm.register(rp);
			}
		}
	}

	/**
	 * Hook for subclasses to react to this control becoming detached (no longer displayed).
	 *
	 * <p>
	 * Called after the attached flag is cleared but before detach listeners fire. If this control
	 * implements {@link RoutingParticipant}, it is automatically unregistered from the
	 * {@link RouteManager}.
	 * </p>
	 */
	protected void onDetach() {
		if (this instanceof RoutingParticipant rp) {
			RouteManager rm = _reactContext.getRouteManager();
			if (rm != null) {
				rm.unregister(rp);
			}
		}
	}

	/**
	 * Registers a listener that fires whenever this control becomes attached.
	 *
	 * <p>
	 * If this control is already attached at registration time, the listener is invoked
	 * immediately to simplify late registrations.
	 * </p>
	 */
	public final void addAttachListener(Runnable listener) {
		_attachListeners.add(listener);
		if (_attached) {
			listener.run();
		}
	}

	/**
	 * Registers a listener that fires before the {@link #addAttachListener(Runnable) attach listeners}
	 * registered so far: for what they rely on when this control becomes attached.
	 *
	 * <p>
	 * If this control is already attached at registration time, the listener is invoked immediately.
	 * </p>
	 */
	public final void addFirstAttachListener(Runnable listener) {
		_attachListeners.add(0, listener);
		if (_attached) {
			listener.run();
		}
	}

	/**
	 * Unregisters a previously added attach listener.
	 */
	public final void removeAttachListener(Runnable listener) {
		_attachListeners.remove(listener);
	}

	/**
	 * Registers a listener that fires whenever this control becomes detached.
	 */
	public final void addDetachListener(Runnable listener) {
		_detachListeners.add(listener);
	}

	/**
	 * Unregisters a previously added detach listener.
	 */
	public final void removeDetachListener(Runnable listener) {
		_detachListeners.remove(listener);
	}

	/**
	 * Propagates an {@link #attach()} call to the {@link #childControls() children this control
	 * renders}.
	 *
	 * <p>
	 * Deriving the children from the state rather than from a per-container field is what makes the
	 * lifecycle complete: a container that holds a child in its state cannot forget to pass the call
	 * on. Overriding is needed only for children this control does not render itself - see
	 * {@code SlotContentControl}, whose contributed controls are rendered by the matched
	 * {@code <slot>} placeholder while their lifecycle belongs to the contribution.
	 * </p>
	 */
	protected void propagateAttach() {
		for (ReactControl child : childControls()) {
			child.attach();
		}
	}

	/**
	 * Propagates a {@link #detach()} call to the {@link #childControls() children this control
	 * renders}.
	 *
	 * @see #propagateAttach()
	 */
	protected void propagateDetach() {
		for (ReactControl child : childControls()) {
			child.detach();
		}
	}

	/**
	 * Disposes the children this control owns.
	 *
	 * <p>
	 * By default the {@link #ownedChildControls() children in the state} are disposed, which covers a
	 * container that displays exactly what it built. Overriding is needed for children the state does
	 * not show: a container that caches controls it does not display right now (an inactive tab, an
	 * off-screen table cell) must dispose those as well, since nothing else will.
	 * </p>
	 *
	 * <p>
	 * A child the control only borrows must not be disposed here. Declare the state property holding
	 * it with {@link #borrowedState(String)} rather than overriding this method - the declaration also
	 * documents the borrowing at the place where it happens.
	 * </p>
	 */
	protected void cleanupChildren() {
		for (ReactControl child : ownedChildControls()) {
			child.cleanupTree();
		}
	}

	/**
	 * Disposes this control and all its children: detaches the tree (which unregisters it from the
	 * SSE queue), runs cleanup actions, and releases the queue so that it is never registered again.
	 * Called during cleanup and when dynamically removing a child.
	 *
	 * <p>
	 * A disposed control tolerates trailing state updates: {@link #putState(String, Object)} and
	 * state resends become no-ops instead of failing. This is required because stale references can
	 * legitimately reach the control within the running interaction — the very handler that
	 * triggered the disposal may continue on its own control (e.g. a selection handler whose
	 * channel write replaced the presentation containing it).
	 * </p>
	 *
	 * <p>
	 * A child subtree replaced from <em>inside</em> an observer notification is disposed right away,
	 * even if it observes the same source: disposal ends the subtree's registrations, and a
	 * notification that skips a registration disposed before it is reached (as view channels do)
	 * does not deliver the event to the subtree anymore.
	 * </p>
	 *
	 * <p>
	 * Idempotent: disposing an already disposed control is a no-op. A container may therefore dispose
	 * both the children in its state and the ones it keeps in a cache without having to work out which
	 * control appears in both.
	 * </p>
	 *
	 * <p>
	 * A failure - of a hook, a listener, a cleanup action or a child - keeps nothing else of the tree
	 * from being disposed. The first one is thrown when the whole tree is disposed, with the others as
	 * suppressed exceptions, see {@link TeardownScope}. The control counts as disposed in any case and
	 * is not disposed a second time.
	 * </p>
	 */
	public final void cleanupTree() {
		if (_disposed) {
			return;
		}
		_disposed = true;
		TeardownScope.run(() -> {
			detach();
			TeardownScope.run(this::cleanupChildren);
			TeardownScope.run(this::onCleanup);
			List<Runnable> cleanupActions = _cleanupActions;
			_cleanupActions = null;
			if (cleanupActions != null) {
				for (Runnable action : cleanupActions) {
					TeardownScope.run(action);
				}
			}
			_sseQueue = null;
		});
	}

	/**
	 * Serializes a map to a JSON string with context for child initialization.
	 *
	 * @param context
	 *        The view display context, or {@code null}.
	 * @param map
	 *        The map to serialize.
	 */
	public static String toJsonString(ReactContext context, Map<String, Object> map) {
		try {
			StringW sw = new StringW();
			try (JsonWriter writer = new JsonWriter(sw)) {
				writeJsonMap(context, writer, map);
			}
			return sw.toString();
		} catch (IOException ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * Writes a JSON map literal directly to a {@link TagWriter} with context for child
	 * initialization.
	 */
	public static void writeJsonLiteral(ReactContext context, TagWriter out,
			Map<String, Object> map) throws IOException {
		out.append(toJsonString(context, map));
	}

	static void writeJsonMap(ReactContext context, JsonWriter writer,
			Map<String, Object> map) throws IOException {
		writer.beginObject();
		for (Map.Entry<String, Object> entry : map.entrySet()) {
			writer.name(entry.getKey());
			writeJsonValue(context, writer, entry.getValue());
		}
		writer.endObject();
	}

	/**
	 * Writes a single value of the state of a control.
	 *
	 * <p>
	 * A value that has no JSON representation of its own is written as its technical string
	 * representation. That of an object names the object, so an object the current user may not
	 * discover is written as {@link MaskedValues#placeholder()}, see
	 * {@link DiscoverRight#isMasked(Object)}.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	static void writeJsonValue(ReactContext context, JsonWriter writer,
			Object value) throws IOException {
		if (value == null) {
			writer.nullValue();
		} else if (value instanceof String) {
			writer.value((String) value);
		} else if (value instanceof Number) {
			writer.value(((Number) value).doubleValue());
		} else if (value instanceof Boolean) {
			writer.value((Boolean) value);
		} else if (value instanceof Map) {
			writeJsonMap(context, writer, (Map<String, Object>) value);
		} else if (value instanceof ReactControl) {
			((ReactControl) value).writeAsChild(writer);
		} else if (value instanceof DataObject data) {
			data.writeTo(writer);
		} else if (value instanceof Iterable<?> elements) {
			writer.beginArray();
			for (Object element : elements) {
				writeJsonValue(context, writer, element);
			}
			writer.endArray();
		} else {
			writer.value(visible(value).toString());
		}
	}

}
