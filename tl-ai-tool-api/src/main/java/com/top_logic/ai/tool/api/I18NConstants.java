/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;

/**
 * Messages of the tool contract: the texts a tool call is recorded with and the refusals of tool
 * arguments that cannot be converted.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Commit message of a call of the tool with the given name, for a tool that does not describe
	 * its changes itself.
	 *
	 * @en Tool call {0}
	 * @de Tool-Aufruf {0}
	 *
	 * @see Tool#commitMessage(java.util.Map, ToolExecutionContext)
	 */
	public static ResKey1 TOOL_CALL__TOOL;

	/**
	 * A tool argument for a parameter of a primitive type is missing.
	 *
	 * @en Parameter ''{0}'' is required (type {1}), got null.
	 * @de Der Parameter „{0}“ ist erforderlich (Typ {1}), erhalten wurde null.
	 *
	 * @see ToolArgumentCoercionException
	 */
	public static ResKey2 ERROR_ARGUMENT_REQUIRED__PARAMETER_TYPE;

	/**
	 * A tool argument was written as a text that is no JSON value of the expected type.
	 *
	 * @en Parameter ''{0}'': expected {1} as a JSON value, got a text that is no valid JSON: {2}.
	 *     Pass the value itself, not as a string. Inside a text, write a quotation mark as \" or use
	 *     typographic quotes on both sides.
	 * @de Parameter „{0}“: {1} als JSON-Wert erwartet, erhalten wurde ein Text, der kein gültiges
	 *     JSON ist: {2}. Übergeben Sie den Wert selbst, nicht als Zeichenkette. Schreiben Sie ein
	 *     Anführungszeichen innerhalb eines Textes als \" oder verwenden Sie auf beiden Seiten
	 *     typografische Anführungszeichen.
	 *
	 * @see ToolArgumentCoercionException
	 */
	public static ResKey3 ERROR_ARGUMENT_NOT_JSON__PARAMETER_TYPE_REASON;

	/**
	 * A tool argument does not have the type of its parameter.
	 *
	 * @en Parameter ''{0}'': expected {1}, got ''{2}'': {3}
	 * @de Parameter „{0}“: {1} erwartet, erhalten wurde „{2}“: {3}
	 *
	 * @see ToolArgumentCoercionException
	 */
	public static ResKey4 ERROR_ARGUMENT_TYPE_MISMATCH__PARAMETER_TYPE_VALUE_REASON;

	/**
	 * A tool argument names an object of another type than its parameter.
	 *
	 * @en ''{0}'' is not a {1}.
	 * @de „{0}“ ist kein {1}.
	 *
	 * @see ToolArgumentCoercionException
	 */
	public static ResKey2 ERROR_ARGUMENT_WRONG_OBJECT_TYPE__ID_TYPE;

	/**
	 * A record-valued tool argument cannot be built from the given values.
	 *
	 * @en Failed to construct record {0} from {1}: {2}
	 * @de Der Record {0} konnte nicht aus {1} erzeugt werden: {2}
	 *
	 * @see ToolArgumentCoercionException
	 */
	public static ResKey3 ERROR_ARGUMENT_RECORD__TYPE_VALUES_REASON;

	/**
	 * Objects a tool call has changed were changed by a commit of another session.
	 *
	 * @en Objects this turn has changed were changed and saved by somebody else in the meantime, so
	 *     the changes of this turn cannot be saved: {0}
	 * @de Objekte, die dieser Schritt geändert hat, wurden zwischenzeitlich von jemand anderem geändert
	 *     und gespeichert, daher können die Änderungen dieses Schritts nicht gespeichert werden: {0}
	 *
	 * @see ToolExecutionContext#catchUpWithCommits()
	 */
	public static ResKey1 ERROR_CONCURRENT_CHANGE__REASON;

	static {
		initConstants(I18NConstants.class);
	}
}
