/*
 * SPDX-FileCopyrightText: 2006 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;

/**
 * A label provider knows about translating arbitrary application objects into
 * user-readable internationalized string representations that are suitable for
 * being displayed at the user interface.
 * 
 * <p>
 * The sort of application objects that must be understood by an implementation
 * of this interface is defined by the class that declares a
 * {@link LabelProvider} in its interface. For an example, see
 * {@link com.top_logic.layout.form.model.SelectField#setOptionLabelProvider(LabelProvider)}.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface LabelProvider extends Mapping<Object, String> {

	/**
	 * Computes a string representation of the given object. The returned string must be suitable
	 * for being displayed at the user interface.
	 * 
	 * <p>
	 * A TL-Script implementing this method answers the value to display. A text is taken
	 * literally, any other value is replaced with its own label. For <code>null</code>, the label
	 * is empty.
	 * </p>
	 * 
	 * @implNote The result of a script is converted by {@link ToLabel}. The script runs without
	 *           access checks, like the label, icon and color the model computes for an object: it
	 *           represents the object and must not abort the display for a value the user may not
	 *           read.
	 * 
	 * @param object
	 *        The application object, for which a string representation should be computed.
	 * @return The internationalized string representation of the given object.
	 */
	@ScriptConversion(ToLabel.class)
	@ScriptWithoutSecurity
	public String getLabel(Object object);

	@Override
	default String map(Object input) {
		return getLabel(input);
	}

}
