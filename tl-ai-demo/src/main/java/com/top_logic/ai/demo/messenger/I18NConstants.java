/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.messenger;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * Texts of the invoice check that reaches the person on the page "Messages".
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Check of invoice {0}
	 * @de Prüfung der Rechnung {0}
	 */
	public static ResKey1 CHECK_TITLE__NUMBER;

	/**
	 * @en Check the incoming invoice {0} (identifier {1}). Read it and its lines. Then ask me with
	 *     askUser, as a choice with the options "Service received" and "Service missing", whether the
	 *     service was received. Then set the status of the invoice with updateObject: CHECKED if the
	 *     service was received, REJECTED otherwise. End with one sentence on what you did.
	 * @de Prüfe die Eingangsrechnung {0} (Kennung {1}). Lies sie und ihre Positionen. Frage mich dann
	 *     mit askUser als Auswahl mit den Optionen "Leistung erhalten" und "Leistung fehlt", ob die
	 *     Leistung erbracht wurde. Setze danach mit updateObject den Status der Rechnung: CHECKED, wenn
	 *     die Leistung erhalten wurde, sonst REJECTED. Schließe mit einem Satz, was du getan hast.
	 */
	public static ResKey2 CHECK_PROMPT__NUMBER_ID;

	/**
	 * @en This request has already ended: it was answered, timed out or stopped.
	 * @de Diese Anfrage ist schon beendet: Sie wurde beantwortet, ist abgelaufen oder wurde gestoppt.
	 */
	public static ResKey ERROR_REQUEST_ENDED;

	static {
		initConstants(I18NConstants.class);
	}
}
