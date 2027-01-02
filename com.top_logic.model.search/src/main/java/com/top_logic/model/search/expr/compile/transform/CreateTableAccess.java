/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.transform;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Collections;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.TypeContext;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.AnnotatedSearchExpression;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.TableInstances;
import com.top_logic.model.search.expr.interpreter.CollectionValues;

/**
 * Transformation replacing {@link All} expressions by unions of {@link KBQuery} expressions directly
 * accessing corresponding tables. The result is a list, as that of {@link All}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class CreateTableAccess {

	private final TypeContext _typeContext;

	/**
	 * Creates a {@link CreateTableAccess}.
	 *
	 * @param typeContext
	 *        The table types.
	 */
	public CreateTableAccess(TypeContext typeContext) {
		_typeContext = typeContext;
	}

	/**
	 * The given expression with a query for each access to the instances of a type.
	 * 
	 * <p>
	 * The source code of a part that is {@link AnnotatedSearchExpression annotated} with it is dropped,
	 * since it is not the source of the result.
	 * </p>
	 */
	public SearchExpression transform(SearchExpression expr) {
		return switch (expr) {
			case All all -> query(all);
			case AnnotatedSearchExpression annotated -> transform(annotated.getExecutable());
			default -> expr.mapParts(this::transform);
		};
	}

	private SearchExpression query(All expr) {
		TLStructuredType type = expr.instanceType();
		if (!type.tValid()) {
			// The type was deleted since the expression was created. Only an evaluation of the access fails.
			return expr;
		}
		if (type.getModelKind() == ModelKind.CLASS) {
			TLClass classType = (TLClass) type;
			Map<String, Set<TLClass>> typesByTableName = AttributeOperations.typesByTableName(classType);
			SearchExpression result = null;
			for (Entry<String, Set<TLClass>> tableEntry : typesByTableName.entrySet()) {
				String tableName = tableEntry.getKey();
				Set<TLClass> types = tableEntry.getValue();

				try {
					MOClass tableType = (MOClass) _typeContext.getType(tableName);
					TableInstances instances = new TableInstances(classType, tableType, types);
					SearchExpression query =
						SearchExpressionFactory.query(instances, instances.query(), Collections.emptyList(),
							Collections.emptyList(), Collections.emptyList(), null, expr.usesSecurity());
					result = result == null ? query : union(result, query);
				} catch (UnknownTypeException ex) {
					throw new IllegalArgumentException("Reference to undefined table type '" + tableName + "'.", ex);
				}
			}
			return result == null ? literal(Collections.emptyList()) : CollectionValues.asList(result);
		} else {
			return expr;
		}
	}

}
