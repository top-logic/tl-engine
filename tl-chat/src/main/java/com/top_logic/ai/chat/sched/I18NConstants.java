/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.sched;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;

/**
 * What an {@link AgentTask} run reports in the scheduler's task table.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * The run was not started, because the previous one is still working.
	 *
	 * @en The previous run of this task is still working; this run was skipped.
	 * @de Der vorherige Lauf dieser Aufgabe arbeitet noch; dieser Lauf wurde übersprungen.
	 */
	public static ResKey RUN_SKIPPED_STILL_RUNNING;

	/**
	 * The run was not started, because the chat session it would have used is busy.
	 *
	 * @en The chat session of this task is already processing a message; this run was skipped.
	 * @de Die Chat-Sitzung dieser Aufgabe verarbeitet bereits eine Nachricht; dieser Lauf wurde
	 *     übersprungen.
	 */
	public static ResKey RUN_SKIPPED_SESSION_BUSY;

	/**
	 * The task still names an account in {@code run-as}, which is removed.
	 *
	 * @en This task names the account "{0}" in run-as. run-as is removed: the task runs as the agent
	 *     account of its agent. Remove run-as from the configuration of the task.
	 * @de Diese Aufgabe nennt in run-as das Konto "{0}". run-as entfällt: Die Aufgabe läuft als das
	 *     Agentenkonto ihres Agenten. Entfernen Sie run-as aus der Konfiguration der Aufgabe.
	 */
	public static ResKey1 RUN_AS_REMOVED__LOGIN;

	/**
	 * The task waits for approvals, and nobody answers them.
	 *
	 * @en The approval mode Manual needs a responsible person of the agent account "{1}" of the agent
	 *     "{0}": nobody else answers the approvals of its runs. An administrator names a responsible
	 *     person, or the task uses the approval mode Auto approve.
	 * @de Der Genehmigungsmodus Manuell braucht eine verantwortliche Person des Agentenkontos "{1}"
	 *     des Agenten "{0}": Niemand sonst beantwortet die Freigaben seiner Läufe. Ein Administrator
	 *     nennt eine verantwortliche Person, oder die Aufgabe nutzt den Genehmigungsmodus
	 *     Automatisch genehmigen.
	 */
	public static ResKey2 NO_RESPONSIBLE_PERSON__AGENT_ACCOUNT;

	/**
	 * The task waits for approvals, and its responsible person cannot sign in to answer them.
	 *
	 * @en The approval mode Manual needs a responsible person of the agent account "{1}" of the agent
	 *     "{0}" who answers the approvals of its runs. The responsible person "{2}" is locked. An
	 *     administrator names another responsible person, or the task uses the approval mode Auto
	 *     approve.
	 * @de Der Genehmigungsmodus Manuell braucht eine verantwortliche Person des Agentenkontos "{1}"
	 *     des Agenten "{0}", die die Freigaben seiner Läufe beantwortet. Die verantwortliche Person
	 *     "{2}" ist gesperrt. Ein Administrator nennt eine andere verantwortliche Person, oder die
	 *     Aufgabe nutzt den Genehmigungsmodus Automatisch genehmigen.
	 */
	public static ResKey3 RESPONSIBLE_PERSON_LOCKED__AGENT_ACCOUNT_PERSON;

	/**
	 * The prompt to send could not be computed.
	 *
	 * @en The prompt of this task could not be computed: {0}
	 * @de Der Prompt dieser Aufgabe konnte nicht berechnet werden: {0}
	 */
	public static ResKey1 PROMPT_FAILED__MESSAGE;

	/**
	 * The prompt was computed, but it is empty.
	 *
	 * @en The prompt of this task is empty; there is nothing to ask the agent.
	 * @de Der Prompt dieser Aufgabe ist leer; es gibt nichts, was dem Agenten gestellt werden
	 *     könnte.
	 */
	public static ResKey PROMPT_EMPTY;

	/**
	 * The object the run is about could not be computed.
	 *
	 * @en The subject of this task could not be computed: {0}
	 * @de Das Bezugsobjekt dieser Aufgabe konnte nicht berechnet werden: {0}
	 */
	public static ResKey1 SUBJECT_FAILED__MESSAGE;

	/**
	 * The subject expression computed something that is not one object.
	 *
	 * @en The subject expression of this task computed no single object; a run is about one object or
	 *     about none.
	 * @de Der Ausdruck für das Bezugsobjekt dieser Aufgabe hat kein einzelnes Objekt berechnet; ein
	 *     Lauf betrifft ein Objekt oder keines.
	 */
	public static ResKey SUBJECT_NOT_ONE_OBJECT;

	/**
	 * The chat session the run would have been recorded in could not be created.
	 *
	 * @en The chat session for this run could not be created.
	 * @de Die Chat-Sitzung für diesen Lauf konnte nicht angelegt werden.
	 */
	public static ResKey SESSION_NOT_CREATED;

	/**
	 * The agent run ended in an error.
	 *
	 * @en The agent run failed: {0}
	 * @de Der Agentenlauf ist fehlgeschlagen: {0}
	 */
	public static ResKey1 RUN_FAILED__MESSAGE;

	/**
	 * The run was stopped before the agent had finished.
	 *
	 * @en The task was stopped; the agent run was interrupted.
	 * @de Die Aufgabe wurde angehalten; der Agentenlauf wurde abgebrochen.
	 */
	public static ResKey RUN_STOPPED;

	/**
	 * The run was cancelled from outside the task, for example by its cancel marker, before the
	 * agent had finished.
	 *
	 * @en The agent run was cancelled while it worked, for example with aiAgentRunCancel.
	 * @de Der Agentenlauf wurde während der Arbeit abgebrochen, zum Beispiel mit aiAgentRunCancel.
	 */
	public static ResKey RUN_CANCELLED;

	static {
		initConstants(I18NConstants.class);
	}
}
