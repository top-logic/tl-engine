/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import static junit.framework.TestCase.*;

import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.kbbased.storage.CreationDateStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.util.model.ModelService;

/**
 * Checks for attributes computed by a {@link TypedDerivedStorage}.
 */
public class ComputedAttributeChecks {

	/**
	 * Checks the value read through the model and the value computed by the storage.
	 *
	 * @implNote An object such as a {@link Revision} answers an access to its attributes without
	 *           using the storage.
	 */
	public static void assertComputed(Object expected, TLObject object, String attribute) {
		assertEquals(attribute, expected, object.tValueByName(attribute));
		TLStructuredTypePart part = object.tType().getPartOrFail(attribute);
		assertEquals(attribute, expected,
			AttributeOperations.getStorageImplementation(part).getAttributeValue(object, part));
	}

	/**
	 * Checks that the attributes of a module computed with the Java API of an object are empty for
	 * an object of another implementation class.
	 *
	 * @return The number of attributes checked.
	 */
	public static int checkEmptyForOtherImplementation(String moduleName) {
		TLObject other = new TransientObject() {
			// An object of no particular implementation class.
		};

		int checked = 0;
		TLModule module = ModelService.getApplicationModel().getModule(moduleName);
		for (TLClass type : module.getClasses()) {
			for (TLClassPart part : type.getLocalClassParts()) {
				StorageImplementation storage = AttributeOperations.getStorageImplementation(part);
				// The creation date is available for every object.
				if (storage instanceof TypedDerivedStorage && !(storage instanceof CreationDateStorage)) {
					assertNull(part.toString(), storage.getAttributeValue(other, part));
					checked++;
				}
			}
		}
		return checked;
	}

}
