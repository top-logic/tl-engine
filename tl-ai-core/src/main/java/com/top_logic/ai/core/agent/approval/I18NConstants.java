/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;

/**
 * Internationalized messages of the questions to a person.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Please fill in this field.
	 * @de Bitte dieses Feld ausfüllen.
	 */
	public static ResKey ELICITATION_VALUE_MISSING;

	/**
	 * @en This value is not possible here.
	 * @de Dieser Wert ist hier nicht möglich.
	 */
	public static ResKey ELICITATION_VALUE_INVALID;

	/**
	 * @en Please enter a number.
	 * @de Bitte eine Zahl eingeben.
	 */
	public static ResKey ELICITATION_NO_NUMBER;

	/**
	 * @en Please enter a whole number.
	 * @de Bitte eine ganze Zahl eingeben.
	 */
	public static ResKey ELICITATION_NO_INTEGER;

	/**
	 * @en The number must be at least {0}.
	 * @de Die Zahl muss mindestens {0} sein.
	 */
	public static ResKey1 ELICITATION_TOO_SMALL__MIN;

	/**
	 * @en The number must be at most {0}.
	 * @de Die Zahl darf höchstens {0} sein.
	 */
	public static ResKey1 ELICITATION_TOO_LARGE__MAX;

	/**
	 * @en The text needs at least {0} characters.
	 * @de Der Text braucht mindestens {0} Zeichen.
	 */
	public static ResKey1 ELICITATION_TOO_SHORT__MIN;

	/**
	 * @en The text may have at most {0} characters.
	 * @de Der Text darf höchstens {0} Zeichen haben.
	 */
	public static ResKey1 ELICITATION_TOO_LONG__MAX;

	/**
	 * @en Please choose at least {0}.
	 * @de Bitte mindestens {0} auswählen.
	 */
	public static ResKey1 ELICITATION_TOO_FEW__MIN;

	/**
	 * @en Please choose at most {0}.
	 * @de Bitte höchstens {0} auswählen.
	 */
	public static ResKey1 ELICITATION_TOO_MANY__MAX;

	/**
	 * @en Please enter an e-mail address.
	 * @de Bitte eine E-Mail-Adresse eingeben.
	 */
	public static ResKey ELICITATION_NO_EMAIL;

	/**
	 * @en Please enter a complete web address.
	 * @de Bitte eine vollständige Webadresse eingeben.
	 */
	public static ResKey ELICITATION_NO_ADDRESS;

	/**
	 * @en Please enter a date.
	 * @de Bitte ein Datum eingeben.
	 */
	public static ResKey ELICITATION_NO_DATE;

	/**
	 * @en The service expects a text in another form.
	 * @de Der Dienst erwartet einen Text in einer anderen Form.
	 */
	public static ResKey ELICITATION_PATTERN_MISMATCH;

	/**
	 * The question of the card that asks the person to sign in at a service, as the record of
	 * the run keeps it.
	 *
	 * @en {0} wants to use {1}. Please sign in.
	 * @de {0} möchte {1} nutzen. Dafür ist eine Anmeldung nötig.
	 */
	public static ResKey2 SIGN_IN_QUESTION__AGENT_SERVICE;

	/**
	 * The short label of a request to sign in at a service.
	 *
	 * @en Sign-in
	 * @de Anmeldung
	 */
	public static ResKey SIGN_IN_HEADER;

	/**
	 * Where a person signs in at a service without a chat, as the model passes it on.
	 *
	 * @en Settings › Connected applications › Sign in to service
	 * @de Einstellungen › Verbundene Anwendungen › Dienst anmelden
	 */
	public static ResKey SIGN_IN_PATH;

	static {
		initConstants(I18NConstants.class);
	}
}
