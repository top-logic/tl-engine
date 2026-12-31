/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.ai.core.security.RoleAccessPolicy.Cause;
import com.top_logic.ai.core.security.RoleAccessPolicy.Dimension;

/**
 * I18N constants for the agent security package.
 *
 * <p>
 * The refusals a user gets to see when they asked for an agent, a model or an MCP server their roles
 * do not permit. They are written for the person in front of the chat, not for an operator: they name
 * what is unavailable and stop there. The operator's version, which also names the rule, is the
 * English sentence of {@link RoleAccessPolicy.Decision.Denied#message()} in the log.
 * </p>
 *
 * <p>
 * The constants starting with {@code REFUSE_} are what is wrong with a policy itself, see
 * {@link AiToolAccessService#refusals(ToolAccessPolicy)}. They are written for the administrator who
 * edits the policy, and logged when the service refuses to start.
 * </p>
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Error when the computation of the subject of a run answers several objects or no object.
	 *
	 * @en The subject expression computed no single object; a run is about one object or about none.
	 * @de Der Ausdruck für das Bezugsobjekt hat kein einzelnes Objekt berechnet; ein Lauf betrifft ein
	 *     Objekt oder keines.
	 */
	public static ResKey ERROR_SUBJECT_NOT_ONE_OBJECT;

	/**
	 * Refusal shown when a role of the user explicitly forbids the requested agent.
	 *
	 * @en The agent {0} is not available to you: it is excluded for your role {1}.
	 * @de Der Agent {0} steht Ihnen nicht zur Verfügung: Für Ihre Rolle {1} ist er ausgeschlossen.
	 */
	public static ResKey2 AGENT_DENIED_BY_ROLE__AGENT_ROLE;

	/**
	 * Refusal shown when nothing permits the requested agent.
	 *
	 * @en The agent {0} is not available to you. Your roles do not include it.
	 * @de Der Agent {0} steht Ihnen nicht zur Verfügung. Ihre Rollen umfassen ihn nicht.
	 */
	public static ResKey1 AGENT_NOT_GRANTED__AGENT;

	/**
	 * Refusal shown when a role of the user explicitly forbids the requested model.
	 *
	 * @en The model {0} is not available to you: it is excluded for your role {1}.
	 * @de Das Modell {0} steht Ihnen nicht zur Verfügung: Für Ihre Rolle {1} ist es ausgeschlossen.
	 */
	public static ResKey2 MODEL_DENIED_BY_ROLE__MODEL_ROLE;

	/**
	 * Refusal shown when nothing permits the requested model.
	 *
	 * @en The model {0} is not available to you. Your roles do not include it.
	 * @de Das Modell {0} steht Ihnen nicht zur Verfügung. Ihre Rollen umfassen es nicht.
	 */
	public static ResKey1 MODEL_NOT_GRANTED__MODEL;

	/**
	 * Refusal shown when the model an agent is assigned is forbidden to a role of the acting account.
	 *
	 * @en The agent runs on the model {0}, which is excluded for your role. Nothing you can choose
	 *     changes that - please report it to an administrator.
	 * @de Der Agent läuft auf dem Modell {0}, das für Ihre Rolle ausgeschlossen ist. Daran ändert
	 *     keine Auswahl etwas - bitte melden Sie es einem Administrator.
	 */
	public static ResKey1 MODEL_OF_THE_AGENT_DENIED__MODEL;

	/**
	 * Refusal shown when a server an agent declares is forbidden to a role of the acting account.
	 *
	 * @en The agent uses the MCP server {0}, which is excluded for your role. Nothing you can choose
	 *     changes that - please report it to an administrator.
	 * @de Der Agent verwendet den MCP-Server {0}, der für Ihre Rolle ausgeschlossen ist. Daran ändert
	 *     keine Auswahl etwas - bitte melden Sie es einem Administrator.
	 */
	public static ResKey1 SERVER_OF_THE_AGENT_DENIED__SERVER;

	/**
	 * Refusal shown when a request names an agent that is not a conversation partner at all.
	 *
	 * <p>
	 * Says what it is rather than what the roles do not grant: no administrator can grant this one,
	 * so pointing the user at one would send them away for nothing.
	 * </p>
	 *
	 * @en The agent {0} cannot be talked to: the application runs it for you.
	 * @de Mit dem Agenten {0} kann man nicht sprechen: Die Anwendung führt ihn für Sie aus.
	 */
	public static ResKey1 AGENT_NOT_A_PERSONA__AGENT;

	/**
	 * Refusal shown when a request names an agent this application does not have.
	 *
	 * @en There is no agent named {0}.
	 * @de Es gibt keinen Agenten namens {0}.
	 */
	public static ResKey1 UNKNOWN_AGENT__AGENT;

	/**
	 * Refusal shown when a request names a model no provider of this application offers.
	 *
	 * @en There is no model named {0}. Please choose another one.
	 * @de Es gibt kein Modell namens {0}. Bitte wählen Sie ein anderes.
	 */
	public static ResKey1 UNKNOWN_MODEL__MODEL;

	/**
	 * Refusal shown when a request chooses a model although no role lets it choose one at all.
	 *
	 * @en The model {0} is not available to you. Only the model assigned to the agent can be used.
	 * @de Das Modell {0} steht Ihnen nicht zur Verfügung. Verwendet werden kann nur das Modell, das
	 *     dem Agenten zugewiesen ist.
	 */
	public static ResKey1 MODEL_NOT_THE_AGENTS__MODEL;

	/**
	 * Refusal shown when a role of the user explicitly forbids the requested MCP server.
	 *
	 * @en The MCP server {0} is not available to you: it is excluded for your role {1}.
	 * @de Der MCP-Server {0} steht Ihnen nicht zur Verfügung: Für Ihre Rolle {1} ist er
	 *     ausgeschlossen.
	 */
	public static ResKey2 MCP_DENIED_BY_ROLE__SERVER_ROLE;

	/**
	 * Refusal shown when nothing permits the requested MCP server.
	 *
	 * @en The MCP server {0} is not available to you. Your roles do not include it.
	 * @de Der MCP-Server {0} steht Ihnen nicht zur Verfügung. Ihre Rollen umfassen ihn nicht.
	 */
	public static ResKey1 MCP_NOT_GRANTED__SERVER;

	/**
	 * Refusal shown when a request attaches a server although no role lets it attach one at all.
	 *
	 * @en The MCP server {0} is not available to you. This request reaches the servers its agent
	 *     declares.
	 * @de Der MCP-Server {0} steht Ihnen nicht zur Verfügung. Diese Anfrage erreicht die Server, die
	 *     ihr Agent angibt.
	 */
	public static ResKey1 MCP_NOT_THE_AGENTS__SERVER;

	/**
	 * Refusal shown when a request names no agent and the account may run none at all.
	 *
	 * <p>
	 * Its own sentence rather than the name of the agent the request would have fallen back to: that
	 * name is one nobody chose and nobody can act on.
	 * </p>
	 *
	 * @en No agent is available to you. Ask an administrator to permit one for your role.
	 * @de Ihnen steht kein Agent zur Verfügung. Bitten Sie einen Administrator, Ihrer Rolle einen zu
	 *     erlauben.
	 */
	public static ResKey NO_AGENT_AVAILABLE;

	/**
	 * Refusal: the policy names a role the application does not have.
	 *
	 * @en The role {0} does not exist.
	 * @de Die Rolle {0} gibt es nicht.
	 */
	public static ResKey1 REFUSE_UNKNOWN_ROLE__ROLE;

	/**
	 * Refusal of a policy naming an agent the application does not have.
	 *
	 * @en The agent {0} does not exist.
	 * @de Den Agenten {0} gibt es nicht.
	 */
	public static ResKey1 REFUSE_UNKNOWN_AGENT__AGENT;

	/**
	 * Refusal of a policy naming a model the application does not have.
	 *
	 * @en The model {0} does not exist.
	 * @de Das Modell {0} gibt es nicht.
	 */
	public static ResKey1 REFUSE_UNKNOWN_MODEL__MODEL;

	/**
	 * Refusal of a policy naming an MCP server the application does not have.
	 *
	 * @en The MCP server {0} does not exist.
	 * @de Den MCP-Server {0} gibt es nicht.
	 */
	public static ResKey1 REFUSE_UNKNOWN_MCP_SERVER__SERVER;

	/**
	 * Refusal: an entry has no name.
	 *
	 * @en {0}: an entry has no name. Each entry names one capability, tool, agent, model or MCP server.
	 * @de {0}: Ein Eintrag hat keinen Namen. Jeder Eintrag nennt eine Tool-Gruppe, ein Tool, einen Agenten,
	 *     ein Modell oder einen MCP-Server.
	 */
	public static ResKey1 REFUSE_ENTRY_WITHOUT_NAME__WHERE;

	/**
	 * Refusal: an entry holds a list of names, or a name with spaces around it.
	 *
	 * @en {0}: the entry "{1}" is not a single name. Write one entry for each name, without commas and
	 *     without spaces around it.
	 * @de {0}: Der Eintrag "{1}" ist kein einzelner Name. Für jeden Namen ist ein eigener Eintrag nötig, ohne
	 *     Kommas und ohne Leerzeichen am Rand.
	 */
	public static ResKey2 REFUSE_ENTRY_NOT_ONE_NAME__WHERE_NAME;

	/**
	 * Refusal: the policy names roles and says nothing about unattended runs.
	 *
	 * @en No limit is stated for runs where nobody can confirm a call. A policy that names roles has to
	 *     state one.
	 * @de Für Läufe, in denen niemand einen Aufruf bestätigen kann, ist keine Obergrenze festgelegt. Eine
	 *     Richtlinie, die Rollen nennt, muss eine festlegen.
	 */
	public static ResKey REFUSE_BACKGROUND_ALLOWLIST_UNDECLARED;

	/**
	 * Names the permissions of all users inside a message about one of their entries.
	 *
	 * @en All users
	 * @de Alle Benutzer
	 */
	public static ResKey WHERE_ALL_USERS;

	/**
	 * Names a tool group inside a message about one of its entries.
	 *
	 * @en Tool group {0}
	 * @de Tool-Gruppe {0}
	 */
	public static ResKey1 WHERE_TOOL_GROUP__GROUP;

	/**
	 * Names what a role says about agents inside a message about one of its entries.
	 *
	 * @en Agents of the role {0}
	 * @de Agenten der Rolle {0}
	 */
	public static ResKey1 WHERE_AGENT_ACCESS__ROLE;

	/**
	 * Names what a role says about models inside a message about one of its entries.
	 *
	 * @en Models of the role {0}
	 * @de Modelle der Rolle {0}
	 */
	public static ResKey1 WHERE_MODEL_ACCESS__ROLE;

	/**
	 * Names what a role says about MCP servers inside a message about one of its entries.
	 *
	 * @en MCP servers of the role {0}
	 * @de MCP-Server der Rolle {0}
	 */
	public static ResKey1 WHERE_MCP_ACCESS__ROLE;

	/**
	 * Names the background limit inside a message about one of its entries.
	 *
	 * @en Background allow list
	 * @de Obergrenze für unbeaufsichtigte Läufe
	 */
	public static ResKey WHERE_BACKGROUND_ALLOWLIST;

	/**
	 * Names a role's permissions inside a message about one of its entries.
	 *
	 * @en Role {0}, permissions
	 * @de Rolle {0}, Berechtigungen
	 */
	public static ResKey1 WHERE_ROLE_GRANTS__ROLE;

	/**
	 * Names a role's refusals inside a message about one of its entries.
	 *
	 * @en Role {0}, refusals
	 * @de Rolle {0}, Verbote
	 */
	public static ResKey1 WHERE_ROLE_DENIES__ROLE;

	/**
	 * Warning: a tool is listed in more than one tool group.
	 *
	 * @en The tool "{0}" is assigned to several tool groups: {1}. A tool is in one group only, "{2}"
	 *     applies.
	 * @de Das Tool "{0}" ist mehreren Tool-Gruppen zugeordnet: {1}. Ein Tool gehört nur zu einer
	 *     Gruppe, es gilt "{2}".
	 */
	public static ResKey3 WARN_TOOL_IN_SEVERAL_GROUPS__TOOL_GROUPS_EFFECTIVE;

	/**
	 * Warning: an MCP server is listed in more than one tool group.
	 *
	 * @en The MCP server "{0}" is assigned to several tool groups: {1}. The tools of a server are in
	 *     one group only, "{2}" applies.
	 * @de Der MCP-Server "{0}" ist mehreren Tool-Gruppen zugeordnet: {1}. Die Tools eines Servers
	 *     gehören nur zu einer Gruppe, es gilt "{2}".
	 */
	public static ResKey3 WARN_SERVER_IN_SEVERAL_GROUPS__SERVER_GROUPS_EFFECTIVE;

	/**
	 * The refusal of one decision, in the acting user's language.
	 *
	 * @param dimension
	 *        What the refused name is.
	 * @param cause
	 *        Why it was refused.
	 * @param name
	 *        The refused name.
	 * @param roleName
	 *        The role that forbids it, or <code>null</code> unless the cause is a role's refusal.
	 * @return The message to show, never <code>null</code>.
	 */
	public static ResKey denial(Dimension dimension, Cause cause, String name, String roleName) {
		switch (dimension) {
			case MODEL:
				if (cause == Cause.AGENTS_OWN_DENIED) {
					return MODEL_OF_THE_AGENT_DENIED__MODEL.fill(name);
				}
				if (cause == Cause.ROLE_DENY) {
					return MODEL_DENIED_BY_ROLE__MODEL_ROLE.fill(name, roleName);
				}
				return cause == Cause.NOT_THE_AGENTS
					? MODEL_NOT_THE_AGENTS__MODEL.fill(name)
					: MODEL_NOT_GRANTED__MODEL.fill(name);
			case MCP_SERVER:
				if (cause == Cause.AGENTS_OWN_DENIED) {
					return SERVER_OF_THE_AGENT_DENIED__SERVER.fill(name);
				}
				if (cause == Cause.ROLE_DENY) {
					return MCP_DENIED_BY_ROLE__SERVER_ROLE.fill(name, roleName);
				}
				return cause == Cause.NOT_THE_AGENTS
					? MCP_NOT_THE_AGENTS__SERVER.fill(name)
					: MCP_NOT_GRANTED__SERVER.fill(name);
			default:
				if (cause == Cause.INFRASTRUCTURE_AGENT) {
					return AGENT_NOT_A_PERSONA__AGENT.fill(name);
				}
				// An agent has no counterpart of "what the agent itself uses", so the section default
				// can only ever refuse it outright - NOT_THE_AGENTS cannot arise here.
				return cause == Cause.ROLE_DENY
					? AGENT_DENIED_BY_ROLE__AGENT_ROLE.fill(name, roleName)
					: AGENT_NOT_GRANTED__AGENT.fill(name);
		}
	}

	static {
		initConstants(I18NConstants.class);
	}
}
