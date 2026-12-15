/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants for the environment block.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Heading of the application-context section inside the environment block. Read by the model,
	 * in the language of the account the run acts for.
	 *
	 * @en Application context - what this application states about the situation:
	 * @de Anwendungskontext - was diese Anwendung über die Situation angibt:
	 */
	public static ResKey ENVIRONMENT_CONTEXT_HEADING;

	/**
	 * Heading of the user-preferences section inside the environment block. Read by the model, in
	 * the language of the account the run acts for.
	 *
	 * @en User preferences - what this user asked for:
	 * @de Benutzerpräferenzen - worum dieser Benutzer gebeten hat:
	 */
	public static ResKey ENVIRONMENT_PREFERENCES_HEADING;

	/**
	 * Heading of the memories section inside the environment block. Read by the model, in the
	 * language of the account the run acts for.
	 *
	 * @en What you know about this user - kept from earlier conversations, with their agreement:
	 * @de Was Sie über diesen Benutzer wissen - aus früheren Unterhaltungen, mit seinem Einverständnis gespeichert:
	 */
	public static ResKey ENVIRONMENT_MEMORIES_HEADING;

	/**
	 * Names a memory that says how the user wants to be served. Read by the model.
	 *
	 * @en Preference
	 * @de Präferenz
	 */
	public static ResKey MEMORY_KIND_PREFERENCE;

	/**
	 * Names a memory that states something about the user or their work. Read by the model.
	 *
	 * @en Fact
	 * @de Tatsache
	 */
	public static ResKey MEMORY_KIND_FACT;

	/**
	 * Names a memory that records a judgement the user passed on the work. Read by the model.
	 *
	 * @en Feedback
	 * @de Rückmeldung
	 */
	public static ResKey MEMORY_KIND_FEEDBACK;

	/**
	 * Label of the turn number inside the per-turn context block. Read by the model, in the
	 * language of the account the run acts for.
	 *
	 * @en Turn
	 * @de Turn
	 */
	public static ResKey TURN_CONTEXT_TURN;

	/**
	 * Label of the time of day inside the per-turn context block. Read by the model, in the
	 * language of the account the run acts for.
	 *
	 * @en Time
	 * @de Uhrzeit
	 */
	public static ResKey TURN_CONTEXT_TIME;

	/**
	 * Label of the name of the user, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en User
	 * @de Benutzer
	 */
	public static ResKey SITUATION_USER;

	/**
	 * Label of the language of the user, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en Language
	 * @de Sprache
	 */
	public static ResKey SITUATION_LANGUAGE;

	/**
	 * Label of the current date, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en Date
	 * @de Datum
	 */
	public static ResKey SITUATION_DATE;

	/**
	 * Label of the name of the agent, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en Agent
	 * @de Agent
	 */
	public static ResKey SITUATION_AGENT;

	/**
	 * Label of the model that answers, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en Model
	 * @de Modell
	 */
	public static ResKey SITUATION_MODEL;

	/**
	 * Label of the name of the application, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en Application
	 * @de Anwendung
	 */
	public static ResKey SITUATION_APPLICATION;

	/**
	 * Label of the list of capabilities the run cannot use, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en Capabilities out of reach for you now
	 * @de Fähigkeiten, die Sie jetzt nicht nutzen können
	 */
	public static ResKey SITUATION_CAPABILITIES;

	/**
	 * Stands for a value that is empty, in the per-turn context block of a conversation
	 * in which the value has changed. Read by the model, in the language of the account the run acts
	 * for.
	 *
	 * @en none
	 * @de nicht vorhanden
	 */
	public static ResKey SITUATION_NONE;

	/**
	 * Error message when a preference text is longer than the configured cap.
	 *
	 * @en Your preferences are {0} characters long; at most {1} are allowed. They are sent with
	 *     every request, so keep them short.
	 * @de Ihre Präferenzen sind {0} Zeichen lang; erlaubt sind höchstens {1}. Sie werden mit jeder
	 *     Anfrage gesendet, halten Sie sie daher kurz.
	 */
	public static ResKey2 PREFERENCES_TOO_LONG__LENGTH_LIMIT;

	/**
	 * Error message when a system prompt uses a placeholder the harness cannot fill.
	 *
	 * @en Unknown placeholder(s) in the system prompt: {0}. Known are: {1}
	 * @de Unbekannte Platzhalter im System-Prompt: {0}. Bekannt sind: {1}
	 */
	public static ResKey2 UNKNOWN_PLACEHOLDER__NAMES_KNOWN;

	/**
	 * Error message when an entry of the subject types names a type that the model does not have.
	 *
	 * @en The model has no class "{0}".
	 * @de Das Modell hat keine Klasse "{0}".
	 */
	public static ResKey1 UNKNOWN_SUBJECT_TYPE__NAME;

	static {
		initConstants(I18NConstants.class);
	}
}
