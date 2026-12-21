/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants for the agent package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Error message when an agent or skill name uses the prefix reserved for the definitions shipped
	 * with TopLogic.
	 *
	 * @see ReservedPrefixConstraint
	 *
	 * @en The prefix ''{0}'' is reserved for the definitions shipped with TopLogic: {1}
	 * @de Das Präfix „{0}“ ist für die mit TopLogic ausgelieferten Definitionen reserviert: {1}
	 */
	public static ResKey2 RESERVED_PREFIX_ERROR__PREFIX_NAME;

	/**
	 * Error message when an agent or skill name is already in use.
	 *
	 * @en The name ''{0}'' is already in use.
	 * @de Der Name ''{0}'' ist bereits in Gebrauch.
	 */
	public static ResKey1 DUPLICATE_NAME_ERROR__NAME;

	/**
	 * Error message when an agent or skill name starts or ends with a blank.
	 *
	 * <p>
	 * A database that ignores trailing blanks would find such a record also for the name without
	 * the blank.
	 * </p>
	 *
	 * @en The name ''{0}'' must not start or end with a blank.
	 * @de Der Name ''{0}'' darf nicht mit einem Leerzeichen beginnen oder enden.
	 */
	public static ResKey1 OUTER_BLANK_ERROR__NAME;

	/**
	 * Success message after exporting instances to the data folder.
	 *
	 * @en Instances exported to development environment.
	 * @de Instanzen in die Entwicklungsumgebung übernommen.
	 */
	public static ResKey EXPORT_TO_DEV_ENV_SUCCESS;

	/**
	 * Error message when exporting instances to the data folder fails.
	 *
	 * @en Failed to export instances to development environment.
	 * @de Fehler beim Übernehmen der Instanzen in die Entwicklungsumgebung.
	 */
	public static ResKey EXPORT_TO_DEV_ENV_ERROR;

	/**
	 * Success message after re-importing instances from the data folder, discarding any runtime
	 * edits and restoring the code-baked definition.
	 *
	 * @en Instances reset from development environment.
	 * @de Instanzen aus Entwicklungsumgebung zurückgesetzt.
	 */
	public static ResKey IMPORT_FROM_DEV_ENV_SUCCESS;

	/**
	 * Error message when re-importing instances from the data folder fails (file missing or
	 * unreadable, XML invalid, importer failure).
	 *
	 * @en Failed to reset instances from development environment.
	 * @de Fehler beim Zurücksetzen der Instanzen aus der Entwicklungsumgebung.
	 */
	public static ResKey IMPORT_FROM_DEV_ENV_ERROR;

	/**
	 * Message shown when the import is triggered but no exported data file exists yet.
	 *
	 * @en No development data found. Use "Apply to development environment" first to create the
	 *     export file.
	 * @de Keine Entwicklungsdaten gefunden. Bitte zuerst "In Entwicklungsumgebung übernehmen"
	 *     verwenden, um die Exportdatei zu erzeugen.
	 */
	public static ResKey IMPORT_FROM_DEV_ENV_NO_DATA;

	/**
	 * Error message when the exported data file exists but cannot be parsed.
	 *
	 * @en The development data file is invalid and could not be parsed.
	 * @de Die Entwicklungsdatendatei ist ungültig und konnte nicht gelesen werden.
	 */
	public static ResKey IMPORT_FROM_DEV_ENV_PARSE_ERROR;

	/**
	 * Warning header shown when an import completed but some values could not be imported.
	 *
	 * @en Import completed with problems: {0} issue(s) reported while importing {1} object(s). Some
	 *     data may be incomplete.
	 * @de Import mit Problemen abgeschlossen: {0} Problem(e) beim Importieren von {1} Objekt(en).
	 *     Einige Daten sind möglicherweise unvollständig.
	 */
	public static ResKey2 IMPORT_FROM_DEV_ENV_PARTIAL__PROBLEMS_TOTAL;

	/**
	 * Error message when a configuration names an agent the application does not have.
	 *
	 * @en Unknown agent(s): {0}. Pick the agents from the list.
	 * @de Unbekannte Agenten: {0}. Wählen Sie die Agenten aus der Liste.
	 */
	public static ResKey1 UNKNOWN_AGENTS__NAMES;

	/**
	 * Notice shown in place of an answer when the model ended its turn without one, see
	 * {@link StopReason#NO_ANSWER}.
	 *
	 * @en The agent stopped without an answer. Write "Please continue" to let it carry on.
	 * @de Der Agent hat ohne Antwort aufgehört. Schreiben Sie „Bitte weitermachen“, damit er
	 *     fortfährt.
	 */
	public static ResKey RUN_STOPPED_NO_ANSWER;

	/**
	 * Notice appended to an answer that was cut off at the model's output limit, see
	 * {@link StopReason#OUTPUT_LIMIT}.
	 *
	 * @en The answer is incomplete: it was cut off at the model's output limit. Write "Please
	 *     continue" to get the rest.
	 * @de Die Antwort ist unvollständig: Sie wurde an der Ausgabegrenze des Modells abgeschnitten.
	 *     Schreiben Sie „Bitte weitermachen“, um den Rest zu erhalten.
	 */
	public static ResKey RUN_STOPPED_OUTPUT_LIMIT;

	/**
	 * Notice appended to an answer that was cut off because the conversation and the answer fill the
	 * context window of the model.
	 *
	 * @see AgentResult#contextWindowFull()
	 *
	 * @en The answer is incomplete: the conversation fills the context window of the model. Start a
	 *     new conversation or choose a model with a larger context window.
	 * @de Die Antwort ist unvollständig: Das Gespräch füllt das Kontextfenster des Modells. Beginnen
	 *     Sie ein neues Gespräch oder wählen Sie ein Modell mit größerem Kontextfenster.
	 */
	public static ResKey RUN_STOPPED_CONTEXT_WINDOW;

	/**
	 * Notice appended to the answer of a run that reached its turn limit, see
	 * {@link StopReason#MAX_TURNS}.
	 *
	 * @en The agent reached its limit of steps and answered with what it had by then. Write "Please
	 *     continue" to let it go on.
	 * @de Der Agent hat seine Höchstzahl an Schritten erreicht und mit dem bisherigen Stand geantwortet.
	 *     Schreiben Sie „Bitte weitermachen“, damit er weiterarbeitet.
	 */
	public static ResKey RUN_STOPPED_TURN_LIMIT;

	/**
	 * Commit message of an agent turn whose changes are not described otherwise.
	 *
	 * @en Agent change
	 * @de Änderung durch einen Agenten
	 * @see TransactionScope#begin()
	 */
	public static ResKey AGENT_CHANGE;

	/**
	 * Commit message of an agent turn: the agent's name followed by what the turn changed, see
	 * {@link TurnCommitMessage}.
	 *
	 * @en {0}: {1}
	 * @de {0}: {1}
	 */
	public static ResKey2 AGENT_CHANGE__AGENT_DESCRIPTION;

	/**
	 * Two descriptions of changes made in one turn, the first possibly itself a list, see
	 * {@link TurnCommitMessage}.
	 *
	 * @en {0}; {1}
	 * @de {0}; {1}
	 */
	public static ResKey2 CHANGES__FIRST_NEXT;

	/**
	 * Warning in the agent settings when an agent forces a tool call on a model whose provider does
	 * not accept that.
	 *
	 * @en The provider of the model {0} accepts only the tool choices {1}: a run of this agent that
	 *     forces a tool call fails.
	 * @de Der Anbieter des Modells {0} nimmt nur die Tool-Auswahlen {1} an: Ein Lauf dieses Agenten,
	 *     der einen Tool-Aufruf erzwingt, schlägt fehl.
	 */
	public static ResKey2 WARNING_TOOL_CHOICE_NOT_ACCEPTED__MODEL_CHOICES;

	static {
		initConstants(I18NConstants.class);
	}
}
