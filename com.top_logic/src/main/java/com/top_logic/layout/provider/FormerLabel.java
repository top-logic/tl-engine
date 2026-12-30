/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.provider;

import java.util.function.Predicate;

import com.top_logic.basic.StringServices;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;

/**
 * The label an object had before the changes of the open transaction.
 *
 * <p>
 * It names an object in a message about a change that leaves the object without a label, for example
 * because its name was cleared.
 * </p>
 */
public class FormerLabel {

	private FormerLabel() {
		// Static utility.
	}

	/**
	 * The label of the given object without the changes of the open transaction.
	 *
	 * @param object
	 *        The object to name. An object being edited in a form is named by its stored label.
	 * @param visible
	 *        Whether the receiver of the message may discover the object. Asked without the changes of
	 *        the open transaction, too, since the label belongs to that state.
	 * @return The label, <code>null</code> if there is none: the object is new, had no label or must not
	 *         be named.
	 */
	public static String get(TLObject object, Predicate<? super TLObject> visible) {
		TLObject stored = TLFormObjectBase.editedObject(object);
		if (stored == null || stored.tTransient()) {
			return null;
		}
		KnowledgeItem item = stored.tHandle();
		if (item == null) {
			return null;
		}
		try {
			return item.getKnowledgeBase().withoutModifications(() -> stored.tValid() && visible.test(stored)
				? StringServices.nonEmpty(MetaLabelProvider.INSTANCE.getLabel(stored))
				: null);
		} catch (RuntimeException ex) {
			// An object that is created in the transaction has no values without it.
			return null;
		}
	}

}
