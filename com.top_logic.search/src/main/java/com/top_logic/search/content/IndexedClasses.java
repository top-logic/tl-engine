/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLFullTextRelevant;
import com.top_logic.model.util.TLModelUtil;

/**
 * The classes whose objects the index holds, as the model defines them.
 *
 * <p>
 * The index holds the objects of every concrete class that {@link FullTexts#hasFullText(TLClass)
 * has a full text}, that has at least one
 * {@link FullTexts#getFullTextParts(TLStructuredType) full-text attribute}, and that is not
 * excluded, e.g. because the access configuration declares it internal. A class or module is taken
 * out of the index with the annotation {@link TLFullTextRelevant} set to <code>false</code>.
 * </p>
 *
 * <p>
 * The classes are a snapshot of the model. The index computes them anew after each commit that
 * changes the model, see {@link com.top_logic.search.sync.IndexSync}.
 * </p>
 */
public final class IndexedClasses {

	private final Map<TLClass, IndexedClass> _byClass;

	private IndexedClasses(Map<TLClass, IndexedClass> byClass) {
		_byClass = byClass;
	}

	/**
	 * The indexed classes of the given model.
	 *
	 * @param model
	 *        The application model.
	 * @param excluded
	 *        Classes whose objects are never indexed, whatever the model says.
	 */
	public static IndexedClasses of(TLModel model, Predicate<? super TLClass> excluded) {
		Map<String, IndexedClass> sorted = new TreeMap<>();
		for (TLModule module : model.getModules()) {
			for (TLClass type : module.getClasses()) {
				if (type.isAbstract() || !FullTexts.hasFullText(type) || excluded.test(type)) {
					continue;
				}
				List<TLStructuredTypePart> parts = FullTexts.getFullTextParts(type);
				if (parts.isEmpty()) {
					continue;
				}
				sorted.put(TLModelUtil.qualifiedName(type), new IndexedClass(type, parts));
			}
		}
		Map<TLClass, IndexedClass> byClass = new LinkedHashMap<>();
		for (IndexedClass indexed : sorted.values()) {
			byClass.put(indexed.type(), indexed);
		}
		return new IndexedClasses(byClass);
	}

	/**
	 * The indexed classes.
	 */
	public Collection<IndexedClass> all() {
		return _byClass.values();
	}

	/**
	 * The indexed class of the given object, or <code>null</code> when it is not indexed.
	 */
	public IndexedClass forObject(TLObject object) {
		return object.tType() instanceof TLClass clazz ? forClass(clazz) : null;
	}

	/**
	 * The indexed class of the given class, or <code>null</code> when its objects are not indexed.
	 */
	public IndexedClass forClass(TLClass clazz) {
		return _byClass.get(clazz);
	}

	/**
	 * Every class whose objects are indexed; all of them are concrete.
	 */
	public Set<TLClass> concreteClasses() {
		return _byClass.keySet();
	}

	/**
	 * The qualified names of the indexed classes.
	 */
	public List<String> names() {
		List<String> result = new ArrayList<>(_byClass.size());
		for (TLClass type : _byClass.keySet()) {
			result.add(TLModelUtil.qualifiedName(type));
		}
		return result;
	}

	/**
	 * A description of everything the content of the index depends on in the model: the indexed
	 * classes, their labels in the languages of the application, their attributes, how the values of
	 * these become text, which of them are embedded and which are filters.
	 */
	public String describe() {
		StringBuilder result = new StringBuilder();
		for (IndexedClass indexed : _byClass.values()) {
			result.append(TLModelUtil.qualifiedName(indexed.type()));
			result.append(" labels=").append(indexed.typeLabels()).append(" embedded-label=")
				.append(indexed.defaultTypeLabel());
			for (TLStructuredTypePart part : indexed.parts()) {
				result.append(' ').append(part.getName()).append('=')
					.append(FullTexts.getExtractor(part).getClass().getName());
				if (IndexedClass.isEmbedded(part)) {
					result.append("+embedded");
				}
			}
			for (TLStructuredTypePart filter : indexed.filters()) {
				result.append(" filter=").append(filter.getName());
			}
			result.append('\n');
		}
		return result.toString();
	}

}
