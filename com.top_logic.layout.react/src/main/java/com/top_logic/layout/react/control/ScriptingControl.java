/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Headless interface-interface of a {@link ReactControl}.
 *
 * <p>
 * These methods expose the control tree, its data state and its action space without rendering or
 * invoking anything, so that a headless consumer (the script recorder or an AI agent driving the
 * session) can observe a control and address it semantically. They reuse the very same state map
 * and command dispatch that the browser client uses, so there is a single source of truth for what
 * a control looks like and what it can do. Acting on a control goes through the inherited
 * {@link #executeCommand(String, java.util.Map)}.
 * </p>
 *
 * <p>
 * Declared in the control package rather than the headless layer so that a control can describe
 * itself to the agent without depending on the headless layer.
 * </p>
 */
public interface ScriptingControl extends ReactCommandTarget {

	/**
	 * The set of command IDs this control accepts via {@link #executeCommand(String, java.util.Map)}.
	 *
	 * <p>
	 * Derived from the {@link ReactCommandHandler @ReactCommandHandler}-annotated methods of this control's class.
	 * This is the raw action space; the headless layer may enrich it with argument schemas (see
	 * {@link com.top_logic.layout.react.scripting.ScriptingNode}).
	 * </p>
	 */
	Set<String> commandNames();

	/**
	 * Whether this control is a purely structural wrapper that the headless projection should
	 * elide, lifting its children into its parent.
	 *
	 * <p>
	 * Layout-only containers (stacks, insets, slots, reload boundaries) carry no task-level meaning
	 * for an agent; emitting them only deepens addresses and bloats the observation. Such controls
	 * override this to return {@code true}. The projection logic stays generic — it asks each control
	 * via this method and never switches on concrete control types — so a new structural container is
	 * handled by overriding this one method, with no change to the projector.
	 * </p>
	 *
	 * @return {@code true} if this control should be elided from the agent projection; {@code false}
	 *         (the default) to appear as an addressable node.
	 */
	boolean scriptingTransparent();

	/**
	 * A stable, semantic name for this control, used as the discriminator in its agent address (e.g.
	 * a bound field name, a tab label, a business-object key).
	 *
	 * <p>
	 * A control whose label state or bound model says nothing stable about it - a calendar titled
	 * by the range it shows, a diagram whose model is its whole content - answers the empty string:
	 * it is addressed by its role alone.
	 * </p>
	 *
	 * @return The name, the empty string for a control addressed by its role alone, or
	 *         {@code null} (the default) to let the projection derive a name from label state or
	 *         the bound model.
	 */
	String scriptingName();

	/**
	 * An explicit semantic role for this control (e.g. {@code "field"}, {@code "table"}), overriding
	 * the role the projection otherwise derives from the React module identifier.
	 *
	 * @return The role, or {@code null} for the default derivation.
	 */
	String scriptingRole();

	/**
	 * The direct child controls the user sees, except the ones displayed for an
	 * {@link #scriptingItems() item}.
	 *
	 * <p>
	 * In the view system the state tree <em>is</em> the control tree: a child control is simply a
	 * {@link ReactControl}-valued entry in the state map (possibly nested inside maps or lists, as
	 * with {@link ReactCompositeControl}'s {@code children} list or a panel's {@code toolbar}). A
	 * container that renders children it does not show - the frames a tile stack covers, the content
	 * of a collapsed group - leaves them out (see {@link ReactControl#visibleChildren()}). The
	 * children are returned in a stable order so that semantic addresses are reproducible across
	 * calls.
	 * </p>
	 *
	 * <p>
	 * A child that is {@link #scriptingVisible() invisible} itself is still contained; the
	 * projection omits it.
	 * </p>
	 */
	List<ReactControl> scriptingChildren();

	/**
	 * The items this control displays with controls of their own, e.g. the rows of a table with
	 * their cell controls.
	 *
	 * <p>
	 * The projection addresses an operable control of an item under a node of the item and omits
	 * the controls of an item the user cannot operate, since this control's projected state already
	 * describes the item, see {@link ScriptingItem}.
	 * </p>
	 *
	 * @return The items, empty for a control displaying none.
	 */
	List<ScriptingItem> scriptingItems();

	/**
	 * Whether the user sees this control.
	 *
	 * <p>
	 * An invisible control is rendered but not shown - it is styled away and keeps its component
	 * state -, so the user can neither read nor operate it. The projection omits it with its
	 * subtree.
	 * </p>
	 *
	 * @return By default, whether the control is not {@link ReactControl#isHidden() hidden}.
	 */
	boolean scriptingVisible();

	/**
	 * Whether this control offers the given command to the user in its current state, and if not,
	 * why.
	 *
	 * <p>
	 * The projection advertises an action only while its command is executable - a command the UI
	 * does not offer (the click of a disabled button, the input into a read-only field) is not part
	 * of what the user can do. A headless dispatch of a command that is not executable is refused
	 * with this state, see
	 * {@link com.top_logic.layout.react.scripting.ScriptingSession#execute(ReactCommandTarget, String, String, Map)}.
	 * </p>
	 *
	 * @param command
	 *        A command of {@link #scriptingCommands()}.
	 * @return {@link ExecutableState#EXECUTABLE} by default.
	 */
	ExecutableState scriptingCommandState(String command);

	/**
	 * The navigation slot under which the given direct child is addressed, or {@code null} if the
	 * child is addressed by its own role and name.
	 *
	 * <p>
	 * A container that swaps its content by a user selection (a tab bar's active tab, a sidebar's
	 * active navigation item, a deck pane's active card) returns a segment naming the
	 * <em>selected entry</em> by its stable configuration identity, e.g. {@code tab[overview]} or
	 * {@code item[administration]} (see {@link #slotSegment(String, String)}). The content subtree
	 * is thereby addressed by the navigation context it belongs to: the same address never resolves
	 * under a different selection, so an action recorded in one context fails loudly instead of
	 * silently targeting a look-alike control of another context. The container's own address stays
	 * independent of its selection state.
	 * </p>
	 *
	 * @param child
	 *        A direct child control (an element of {@link #scriptingChildren()}).
	 * @return The slot segment for the child, or {@code null}.
	 */
	String scriptingChildSlot(ReactControl child);

	/**
	 * Formats a navigation-slot segment for {@link #scriptingChildSlot(ReactControl)}.
	 *
	 * @param role
	 *        The slot role (e.g. {@code "tab"}, {@code "item"}).
	 * @param id
	 *        The stable identifier of the selected entry. Must consist of address-safe characters
	 *        (letters, digits, {@code -} and {@code _}), which holds for configuration identifiers.
	 * @return The segment {@code role[id]}.
	 */
	static String slotSegment(String role, String id) {
		return role + "[" + id + "]";
	}

	/**
	 * A copy of this control's own data state, with all entries that (transitively) hold child
	 * controls removed.
	 *
	 * <p>
	 * The result is the control's semantic, scalar/structural payload (labels, values, flags) as a
	 * headless consumer should see it; embedded child controls are not included here because they are
	 * represented as separate addressable nodes via {@link #scriptingChildren()}.
	 * </p>
	 *
	 * @param mode
	 *        How the objects the control displays are identified.
	 */
	Map<String, Object> scriptingScalarState(ProjectionMode mode);

	/**
	 * The {@link #scriptingScalarState(ProjectionMode) scalar state} in the session-independent
	 * {@link ProjectionMode#KEY} form.
	 */
	default Map<String, Object> scriptingScalarState() {
		return scriptingScalarState(ProjectionMode.KEY);
	}

	/**
	 * The identities of the objects this control displays, by which the script recorder and the
	 * replay translate the {@link com.top_logic.layout.react.control.identity.DisplayedObjectId
	 * object ids} in the arguments of its commands, and by which the
	 * {@link ProjectionMode#AGENT agent projection} identifies the objects.
	 *
	 * @return The identities, {@code null} if the commands of this control take no object ids.
	 */
	ObjectIdentities objectIdentities();

	/**
	 * The commands this control advertises to a headless interface: its {@link #commandNames()} minus its
	 * chrome commands.
	 */
	Set<String> scriptingCommands();

	/**
	 * The declared argument schema of the given command (from its
	 * {@link ReactCommandHandler#params() @ReactCommandHandler params}), so the headless projection can advertise
	 * what a command expects instead of leaving a consumer to guess.
	 *
	 * @param command
	 *        The command ID.
	 * @return The parameter declarations; empty if the command declares none.
	 */
	ReactParam[] scriptingCommandParams(String command);

	/**
	 * The {@link ConfigurationDescriptor} of the typed argument the given command declares, or
	 * {@code null} if it takes a raw {@code Map} (or no arguments).
	 *
	 * <p>
	 * When present, the headless projection advertises the command's argument schema and renders a
	 * recorded step from this one interface, rather than from the (superseded)
	 * {@link #scriptingCommandParams(String) hand-declared params}.
	 * </p>
	 *
	 * @param command
	 *        The command ID.
	 */
	ConfigurationDescriptor scriptingCommandArgsType(String command);
}
