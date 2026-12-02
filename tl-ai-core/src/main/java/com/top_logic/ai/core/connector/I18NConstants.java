/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.connector;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;

/**
 * Internationalization constants for the runs that a connector starts.
 *
 * <p>
 * Each refusal of {@link ConnectorRun#start} says what the connector can tell the person.
 * </p>
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * The request names no connector.
	 *
	 * @en A connector run needs the name of its connector.
	 * @de Ein Lauf eines Konnektors braucht den Namen seines Konnektors.
	 */
	public static ResKey ERROR_NO_CONNECTOR;

	/**
	 * The request names no person, or the anonymous account.
	 *
	 * @en A connector run needs the person whom the connector proved for this message.
	 * @de Ein Lauf eines Konnektors braucht die Person, die der Konnektor für diese Nachricht
	 *     nachgewiesen hat.
	 */
	public static ResKey ERROR_NO_PERSON;

	/**
	 * The request names an agent account, which nobody signs in as.
	 *
	 * @en The account ''{0}'' is an agent account. A connector run acts for a person.
	 * @de Das Konto ''{0}'' ist ein Agentenkonto. Ein Lauf eines Konnektors handelt für eine Person.
	 */
	public static ResKey1 ERROR_AGENT_ACCOUNT__ACCOUNT;

	/**
	 * The request names a locked account.
	 *
	 * @en The account ''{0}'' is locked.
	 * @de Das Konto ''{0}'' ist gesperrt.
	 */
	public static ResKey1 ERROR_ACCOUNT_LOCKED__ACCOUNT;

	/**
	 * The request has no text.
	 *
	 * @en The message is empty.
	 * @de Die Nachricht ist leer.
	 */
	public static ResKey ERROR_NO_MESSAGE;

	/**
	 * The account knows no agent of the requested name.
	 *
	 * @en There is no agent named ''{0}''.
	 * @de Es gibt keinen Agenten mit dem Namen ''{0}''.
	 */
	public static ResKey1 ERROR_UNKNOWN_AGENT__AGENT;

	/**
	 * A run of the conversation still works.
	 *
	 * @en The agent still works on the last message of this conversation. Wait for its answer, or
	 *     stop the run.
	 * @de Der Agent arbeitet noch an der letzten Nachricht dieser Unterhaltung. Warten Sie auf seine
	 *     Antwort, oder stoppen Sie den Lauf.
	 */
	public static ResKey ERROR_CONVERSATION_BUSY;

	static {
		initConstants(I18NConstants.class);
	}
}
