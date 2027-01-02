/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.layout.meta.search.AttributedSearchResultSet;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassProperty;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLI18NKey;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.impl.TLUnionType;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Utilities for the TL-Script search.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class SearchUtil {

	/**
	 * The types searched for in the search query.
	 * <p>
	 * Is not allowed to be called when the {@link FormContext} is not yet created and accessible.
	 * </p>
	 * 
	 * @return The types that the user searches for.
	 */
	public static Set<TLClass> getSearchedTypes(QueryExecutor search) {
		TLType type = search.getResultType();

		return type == null ? Collections.emptySet() : createSearchedTypes(type);
	}

	private static Set<TLClass> createSearchedTypes(TLType type) {
		if (type instanceof TLUnionType) {
			return new HashSet<>(((TLUnionType) type).getSpecializations());
		} else if (type instanceof TLClass) {
			return Collections.singleton((TLClass) type);
		} else {
			return Collections.emptySet();
		}
	}

	/**
	 * Creates the result of a search for display in a table.
	 * 
	 * <p>
	 * The objects are displayed with the columns of the {@link #getSearchedTypes(QueryExecutor) searched
	 * types}. If these are not known, or if the script has delivered something else, the columns are those
	 * of the types of the delivered objects, and each other value is displayed in an object of its own.
	 * </p>
	 * 
	 * @param search
	 *        The executed search.
	 * @param results
	 *        The values delivered by the search.
	 */
	public static AttributedSearchResultSet createResultSet(QueryExecutor search, Collection<?> results) {
		Set<TLClass> searchedTypes = getSearchedTypes(search);
		if (results.stream().allMatch(result -> isInstance(searchedTypes, result))) {
			List<TLObject> objects = results.stream().map(TLObject.class::cast).toList();
			return new AttributedSearchResultSet(objects, searchedTypes, null, null);
		}
		return createResultSetByExample(results);
	}

	/**
	 * Whether the given result can be displayed in a table for the given types.
	 */
	private static boolean isInstance(Set<TLClass> types, Object result) {
		if (types.isEmpty()) {
			return false;
		}
		// Note: A missing value is not displayed.
		return result == null || types.stream().anyMatch(type -> TLModelUtil.isCompatibleInstance(type, result));
	}

	/**
	 * Takes the types of the search from its results.
	 */
	private static AttributedSearchResultSet createResultSetByExample(Collection<?> results) {
		Set<TLClass> types = new HashSet<>();
		TLClass resultType = null;
		TLClass multiResultType = null;
		TLClassProperty resultPart = null;
		TLClassProperty resultsPart = null;
		Collection<TLObject> resultObjects = new ArrayList<>(results.size());
		for (Object result : results) {
			if (result instanceof TLObject item) {
				TLStructuredType type = item.tType();
				if (type instanceof TLClass) {
					types.add((TLClass) type);
				}
				resultObjects.add(item);
			} else {
				boolean multipleResult = false;
				if (result != null) {
					if (result.getClass().isArray()) {
						result = Arrays.asList((Object[]) result);
					}
					if (result instanceof Collection<?> colResult) {
						result = new ArrayList<>(colResult);
						multipleResult = true;
					}
				}
				if (multipleResult) {
					if (multiResultType == null) {
						multiResultType =
							TransientModelFactory.createTransientClass(ModelService.getApplicationModel(),
								"MultiSearchResult");
						resultsPart = TransientModelFactory.addClassProperty(multiResultType, "results",
							TLModelUtil.findType(TypeSpec.OBJECT_TYPE));
						resultsPart.setMultiple(true);
						setLabel(resultsPart, I18NConstants.RESULTS_COLUMN);
						types.add(multiResultType);
					}
					TLObject obj = TransientModelFactory.createTransientObject(multiResultType);
					obj.tUpdate(resultsPart, result);
					resultObjects.add(obj);
				} else {
					if (resultType == null) {
						resultType = TransientModelFactory.createTransientClass(ModelService.getApplicationModel(),
							"SearchResult");
						resultPart = TransientModelFactory.addClassProperty(resultType, "result",
							TLModelUtil.findType(TypeSpec.OBJECT_TYPE));
						setLabel(resultPart, I18NConstants.RESULT_COLUMN);
						types.add(resultType);
					}
					TLObject obj = TransientModelFactory.createTransientObject(resultType);
					obj.tUpdate(resultPart, result);
					resultObjects.add(obj);
				}

			}
		}
		return new AttributedSearchResultSet(resultObjects, types, null, null);
	}

	private static void setLabel(TLClassProperty property, ResKey label) {
		TLI18NKey annotation = TypedConfiguration.newConfigItem(TLI18NKey.class);
		annotation.setValue(label);
		property.setAnnotation(annotation);
	}

}
