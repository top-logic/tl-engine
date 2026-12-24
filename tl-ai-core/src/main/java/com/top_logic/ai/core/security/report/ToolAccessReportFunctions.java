/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import java.util.List;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.Resources;

/**
 * TL-Script functions reporting on the tool access policy: the catalog of all tools, and what the agents
 * of an account or role may use.
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #catalog()} is called <code>aiToolAccessCatalog</code>. The functions over a row
 *           accept no row at all and answer with nothing.
 */
@ScriptPrefix(ToolAccessReportFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class ToolAccessReportFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "aiToolAccess";

	/**
	 * The policies the tool catalog and the effective rights answer for.
	 *
	 * @return The saved and the applied policy, as they are now.
	 */
	@SideEffectFree
	@Label("State of the tool access policy")
	public static ToolAccessState state() {
		return ToolAccessState.current();
	}

	/**
	 * Whether the service applying the tool access policy is running.
	 *
	 * @param state
	 *        The state to ask about.
	 * @return <code>false</code> also without a state.
	 */
	@SideEffectFree
	@Label("Tool access service running")
	public static boolean running(ToolAccessState state) {
		return state != null && state.isRunning();
	}

	/**
	 * Whether a policy is saved that is not yet in effect.
	 *
	 * @param state
	 *        The state to ask about.
	 * @return <code>true</code> until the service is restarted after a change of the policy.
	 */
	@SideEffectFree
	@Label("Saved policy not yet in effect")
	public static boolean pending(ToolAccessState state) {
		return state != null && state.isPending();
	}

	/**
	 * The application service holding the tool access policy, e.g. to open its configuration in the
	 * services administration.
	 * @return The service, whether it is running or not.
	 */
	@SideEffectFree
	@Label("Service of the tool access policy")
	public static BasicRuntimeModule<?> service() {
		return AiToolAccessService.Module.INSTANCE;
	}

	/**
	 * The catalog of all registered tools and of the tools only the clients of an endpoint use, as the
	 * saved policy classifies them.
	 *
	 * @return One entry per tool, the tools without a capability group first. Empty while the service is not
	 *         running.
	 */
	@SideEffectFree
	@Label("Tool catalog")
	public static List<ToolCatalogEntry> catalog() {
		return ToolCatalogReport.rows();
	}

	/**
	 * The qualified name of a tool, as the policy uses it.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return The name, <code>factory.tool</code>.
	 */
	@SideEffectFree
	@Label("Name of a tool")
	public static String toolName(ToolCatalogEntry entry) {
		return entry == null ? null : entry.qualifiedName();
	}

	/**
	 * What a tool does, in one sentence for an administrator.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return The sentence in the language of the current user, or the text written for the
	 *         language model if there is none.
	 */
	@SideEffectFree
	@Label("Description of a tool")
	public static String toolDescription(ToolCatalogEntry entry) {
		return entry == null ? null : ToolAccessLabels.toolDescription(entry);
	}

	/**
	 * The capability group of a tool, or that it has none.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return The display name and the technical name of the group.
	 */
	@SideEffectFree
	@Label("Group of a tool")
	public static String toolGroup(ToolCatalogEntry entry) {
		return entry == null ? null : ToolAccessLabels.toolGroup(entry);
	}

	/**
	 * What makes the capability group of a tool worth looking at twice.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return The risk of the group.
	 */
	@SideEffectFree
	@Label("Risk of a tool")
	public static CapabilityRisk toolRisk(ToolCatalogEntry entry) {
		return entry == null ? null : CapabilityRisk.of(entry.group());
	}

	/**
	 * Whether the tool declares its group itself or the policy assigns it.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return The source in the language of the current user.
	 */
	@SideEffectFree
	@Label("Source of the group of a tool")
	public static String toolGroupSource(ToolCatalogEntry entry) {
		return entry == null ? null : ToolAccessLabels.groupSource(entry.groupSource());
	}

	/**
	 * Who reaches a tool: everyone, the named roles, or nobody but administrators.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return The text in the language of the current user.
	 */
	@SideEffectFree
	@Label("Reachability of a tool")
	public static String toolReachableFor(ToolCatalogEntry entry) {
		return entry == null ? null : ToolAccessLabels.reachability(entry.reachability(), entry.reachingRoles());
	}

	/**
	 * Whether a tool belongs to no capability group and is therefore denied to everyone.
	 *
	 * @param entry
	 *        A row of the tool catalog.
	 * @return <code>true</code> if the tool has no group.
	 */
	@SideEffectFree
	@Label("Tool without a group")
	public static boolean toolUnclassified(ToolCatalogEntry entry) {
		return entry != null && entry.isUnclassified();
	}

	/**
	 * The name of a risk.
	 *
	 * @param risk
	 *        The risk of a tool or of a capability group.
	 * @return The name in the language of the current user, nothing if there is no risk.
	 */
	@SideEffectFree
	@Label("Name of a risk")
	public static String riskLabel(CapabilityRisk risk) {
		return risk == null ? null : StringServices.nonEmpty(ToolAccessLabels.risk(risk));
	}

	/**
	 * Whether granting a capability group of this risk deserves a second thought.
	 *
	 * @param risk
	 *        The risk of a tool or of a capability group.
	 * @return <code>false</code> also without a risk.
	 */
	@SideEffectFree
	@Label("Grant with care")
	public static boolean riskNeedsCare(CapabilityRisk risk) {
		return risk != null && risk.needsCare();
	}

	/**
	 * The accounts and roles whose effective rights can be asked for.
	 *
	 * @return Every account by name, then the roles the running policy configures.
	 */
	@SideEffectFree
	@Label("Accounts and roles")
	public static List<AccessSubject> subjects() {
		return AccessSubject.all();
	}

	/**
	 * The name of an account or role offered for selection.
	 *
	 * @param subject
	 *        The account or role.
	 * @return The name in the language of the current user.
	 */
	@SideEffectFree
	@Label("Name of an account or role")
	public static String subjectLabel(AccessSubject subject) {
		return subject == null ? null : ToolAccessLabels.subject(subject);
	}

	/**
	 * The run modes the effective rights can be asked for.
	 * @return The interactive run first.
	 */
	@SideEffectFree
	@Label("Run modes")
	public static List<RunMode> runModes() {
		return List.of(RunMode.values());
	}

	/**
	 * The name of a run mode offered for selection.
	 *
	 * @param mode
	 *        The run mode.
	 * @return The name in the language of the current user.
	 */
	@SideEffectFree
	@Label("Name of a run mode")
	public static String runModeLabel(RunMode mode) {
		return mode == null ? null : ToolAccessLabels.runMode(mode);
	}

	/**
	 * What the agents of an account or role may use according to the running policy.
	 *
	 * @param subject
	 *        The account or role.
	 * @param mode
	 *        The run mode. Without one, an interactive run.
	 * @return The rights, nothing without an account or role and while the service is not running.
	 */
	@SideEffectFree
	@Label("Effective rights")
	public static EffectiveAccessReport report(AccessSubject subject, RunMode mode) {
		return EffectiveAccessReport.of(subject, mode);
	}

	/**
	 * The sentence naming the roles an account or role holds.
	 *
	 * @param report
	 *        The effective rights of an account or role.
	 * @return The sentence in the language of the current user.
	 */
	@SideEffectFree
	@Label("Roles held")
	public static String heldRoles(EffectiveAccessReport report) {
		return report == null ? null : ToolAccessLabels.heldRoles(report.roleNames());
	}

	/**
	 * The top-level rows of the effective rights.
	 *
	 * @param report
	 *        The effective rights of an account or role.
	 * @return The sections about agents, models and MCP servers, then the capability groups, then the tools
	 *         without a group.
	 */
	@SideEffectFree
	@Label("Rows of the effective rights")
	public static List<EffectiveAccessRow> rows(EffectiveAccessReport report) {
		return report == null ? List.of() : report.rows();
	}

	/**
	 * The rows below a row of the effective rights.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return The rows, empty for a single tool, agent, model or MCP server.
	 */
	@SideEffectFree
	@Label("Rows below a row")
	public static List<EffectiveAccessRow> children(EffectiveAccessRow row) {
		return row == null ? List.of() : row.children();
	}

	/**
	 * What a row of the effective rights is about.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return The name in the language of the current user.
	 */
	@SideEffectFree
	@Label("Name of a row")
	public static String rowLabel(EffectiveAccessRow row) {
		return row == null ? null : row.label();
	}

	/**
	 * Whether what a row is about may be used.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return Nothing for the heading of a section, whose rows have a verdict each.
	 */
	@SideEffectFree
	@Label("Verdict of a row")
	public static Boolean rowAllowed(EffectiveAccessRow row) {
		return row == null || row.verdict() == null ? null : row.verdict() == ToolAccessVerdict.ALLOWED;
	}

	/**
	 * The verdict of a row in words.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return Nothing for the heading of a section, whose rows have a verdict each.
	 */
	@SideEffectFree
	@Label("Verdict of a row in words")
	public static String rowVerdict(EffectiveAccessRow row) {
		return row == null || row.verdict() == null ? null : ToolAccessLabels.verdict(row.verdict());
	}

	/**
	 * What makes the capability group of a row worth looking at twice.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return The risk of the group, nothing for a row about something else.
	 */
	@SideEffectFree
	@Label("Risk of a row")
	public static CapabilityRisk rowRisk(EffectiveAccessRow row) {
		return row == null ? null : row.risk();
	}

	/**
	 * How many entries a section or a capability group holds.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return Nothing for a single tool, agent, model or MCP server.
	 */
	@SideEffectFree
	@Label("Number of entries of a row")
	public static Double rowCount(EffectiveAccessRow row) {
		Integer count = row == null ? null : row.count();
		return count == null ? null : SearchExpression.toNumber(count.intValue());
	}

	/**
	 * The rule that decided, and the rule it overrode.
	 *
	 * @param row
	 *        A row of the effective rights.
	 * @return The sentences in the language of the current user.
	 */
	@SideEffectFree
	@Label("Deciding rule of a row")
	public static String rowProvenance(EffectiveAccessRow row) {
		return row == null ? null : row.provenance();
	}

	/**
	 * The sentences belonging to the effective rights of an account or role.
	 *
	 * @param report
	 *        The effective rights of an account or role.
	 * @return The notes in the order they are shown in.
	 */
	@SideEffectFree
	@Label("Notes on the effective rights")
	public static List<AccessNote> notes(EffectiveAccessReport report) {
		return report == null ? List.of() : report.notes();
	}

	/**
	 * The text of a note.
	 *
	 * @param note
	 *        One of the notes.
	 * @return The text in the language of the current user.
	 */
	@SideEffectFree
	@Label("Text of a note")
	public static String noteText(AccessNote note) {
		return note == null ? null : Resources.getInstance().getString(note.message());
	}

	/**
	 * Whether a note reports something to look at, rather than how to read the rows.
	 *
	 * @param note
	 *        One of the notes.
	 * @return <code>true</code> for a warning, <code>false</code> for an explanation.
	 */
	@SideEffectFree
	@Label("Note is a warning")
	public static boolean noteWarning(AccessNote note) {
		return note != null && note.warning();
	}

}
