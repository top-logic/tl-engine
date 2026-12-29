/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.migration.MigrationPostProcessor;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.list.FastList;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;

/**
 * The parts of a model module as they are stored in the {@link KnowledgeBase}, for a
 * {@link MigrationPostProcessor}, which runs without the model service.
 */
class StoredModel {

	private final KnowledgeBase _kb;

	private final String _moduleName;

	/**
	 * Creates a {@link StoredModel}.
	 *
	 * @param kb
	 *        The knowledge base to read.
	 * @param moduleName
	 *        The name of the model module the types are looked up in.
	 */
	StoredModel(KnowledgeBase kb, String moduleName) {
		_kb = kb;
		_moduleName = moduleName;
	}

	/** The class with the given local name. */
	KnowledgeItem type(String name) {
		return find(ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE,
			ApplicationObjectUtil.META_ELEMENT_MODULE_REF, module(), name);
	}

	/** The property or reference with the given name in the given class. */
	KnowledgeItem part(KnowledgeItem type, String name) {
		return find(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE,
			ApplicationObjectUtil.META_ELEMENT_ATTR, type, name);
	}

	/** The classifier with the given name in the enumeration with the given local name. */
	KnowledgeItem classifier(String enumeration, String name) {
		KnowledgeItem owner = find(FastList.OBJECT_NAME,
			ApplicationObjectUtil.META_ELEMENT_MODULE_REF, module(), enumeration);
		return find(FastListElement.OBJECT_NAME, FastListElement.OWNER_ATTRIBUTE, owner, name);
	}

	/** The links storing the values of the given reference in the generic association storage. */
	List<KnowledgeAssociation> links(KnowledgeItem type, String reference) {
		String links = ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION_BASE;
		return _kb.search(queryUnresolved(
			filter(
				anyOf(links),
				eqBinary(
					reference(links, ApplicationObjectUtil.META_ATTRIBUTE_ATTR),
					literal(part(type, reference)))),
			KnowledgeAssociation.class));
	}

	/** The value of the given single-valued reference for each object that has one. */
	Map<KnowledgeItem, KnowledgeItem> values(KnowledgeItem type, String reference) {
		Map<KnowledgeItem, KnowledgeItem> result = new HashMap<>();
		for (KnowledgeAssociation link : links(type, reference)) {
			result.put(link.getSourceObject(), link.getDestinationObject());
		}
		return result;
	}

	private KnowledgeItem module() {
		return (KnowledgeItem) _kb.getObjectByAttribute(ApplicationObjectUtil.MODULE_OBJECT_TYPE,
			ApplicationObjectUtil.MODULE_NAME_ATTR, _moduleName);
	}

	/** The part of the model with the given name in the given container. */
	private KnowledgeItem find(String table, String containerAttribute, KnowledgeItem container, String name) {
		Iterator<KnowledgeItem> matches = _kb.getObjectsByAttribute(table,
			new String[] { containerAttribute, AbstractWrapper.NAME_ATTRIBUTE }, new Object[] { container, name });
		if (!matches.hasNext()) {
			throw new KnowledgeBaseRuntimeException("There is no '" + name + "' in the table '" + table
				+ "' of the module '" + _moduleName + "'.");
		}
		return matches.next();
	}

}
