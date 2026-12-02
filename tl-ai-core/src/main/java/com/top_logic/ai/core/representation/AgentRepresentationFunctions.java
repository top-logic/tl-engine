/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import java.util.Arrays;
import java.util.stream.Collectors;

import com.top_logic.ai.core.representation.AgentRepresentations.Level;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions that describe objects for a language model.
 *
 * @see AgentRepresentation
 */
@ScriptPrefix("agent")
public class AgentRepresentationFunctions extends TLScriptFunctions {

	/**
	 * The description of an object for a language model, as the {@link AgentRepresentation} of its
	 * type defines it.
	 *
	 * <p>
	 * The same text the tools of the agent show for the object, e.g. for the first message of a chat,
	 * an own tool or a contribution to a prompt. So an object looks the same to the agent wherever it
	 * meets it.
	 * </p>
	 *
	 * @param object
	 *        The object to describe.
	 * @param level
	 *        Which description: <code>"full"</code> for the complete description of the object,
	 *        <code>"brief"</code> for a single line, as shown in a list.
	 * @return The description as <i>Markdown</i>; <code>null</code> if the type of the object has no
	 *         such description, the acting user may not read the object, or the description failed.
	 */
	@Label("Description of an object for an agent")
	public static String representation(TLObject object, @StringDefault(AgentRepresentation.FULL) String level) {
		Level resolved = Level.byExternalName(level);
		if (resolved == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_LEVEL__LEVEL_EXPECTED.fill(level,
				Arrays.stream(Level.values()).map(Level::externalName).collect(Collectors.joining(", "))));
		}
		return AgentRepresentations.represent(AgentRepresentations.currentReader(), object, resolved);
	}

	/**
	 * A reference to an object in a description for a language model, in the form in which the tools
	 * of the agent name an object: its label and its identifier.
	 *
	 * <p>
	 * Used in an HTML literal, the reference is a link that becomes the <i>Markdown</i> link
	 * <code>[label](tl:id)</code>. Added to a string, it is this <i>Markdown</i> link. An object the
	 * acting user may not read is masked.
	 * </p>
	 *
	 * @param object
	 *        The object to refer to.
	 * @return The reference; <code>null</code> for no object.
	 */
	@Label("Reference to an object for an agent")
	public static AgentReference ref(TLObject object) {
		if (object == null) {
			return null;
		}
		return AgentReference.of(AgentRepresentations.currentReader(), object);
	}
}
