/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform.sql;

import static com.top_logic.knowledge.search.ExpressionFactory.*;
import static com.top_logic.knowledge.search.ExpressionFactory.union;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseClusterTest;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOCollectionImpl;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.BranchParam;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.Order;
import com.top_logic.knowledge.search.ParameterDeclaration;
import com.top_logic.knowledge.search.RangeParam;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.search.RevisionQuery.LoadStrategy;
import com.top_logic.knowledge.search.RevisionQueryArguments;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DialectSQL;

/**
 * Tests searching objects that are not {@link InSet in a set}, and other conditions whose negation
 * must find exactly the remaining objects.
 * 
 * <p>
 * The expected result of each query is computed in Java from the same objects.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestNegatedInSet extends AbstractDBKnowledgeBaseClusterTest {

	/** Value of {@link #AB1_NAME} of the links looked for. */
	private static final String X = "x";

	/** Value of {@link #AB1_NAME} of links with another meaning. */
	private static final String Y = "y";

	private static final String EMPTY_SET = "empty set";

	private static final String OTHER_TYPES = "referenced polymorphic objects in set of other types";

	/** Variants whose set contains none of the tested objects. */
	private static final Set<String> WITHOUT_MEMBERS = Set.of(EMPTY_SET, OTHER_TYPES);

	private static final String FLEX = "flexAttribute";

	private static final String REF1 = REFERENCE_MONO_CUR_GLOBAL_NAME;

	private static final String REF2 = REFERENCE_POLY_CUR_GLOBAL_NAME;

	/** Set parameter with the value {@link #STRINGS}. */
	private static final String STRINGS_PARAM = "strings";

	/** Set parameter with the first two {@link Data#ds()}. */
	private static final String OBJECTS_PARAM = "objects";

	private static final List<String> STRINGS = Arrays.asList("v", "z");

	/**
	 * The objects a query operates on, as seen in a certain revision.
	 */
	private static class Data {
		final List<KnowledgeObject> _bs = new ArrayList<>();

		final List<KnowledgeObject> _cs = new ArrayList<>();

		final List<KnowledgeObject> _ds = new ArrayList<>();

		final List<KnowledgeObject> _es = new ArrayList<>();

		/** Object of a sub-type of the type of {@link #_ds}. */
		final List<KnowledgeObject> _others = new ArrayList<>();

		final List<KnowledgeAssociation> _links = new ArrayList<>();

		Data() {
			super();
		}

		List<KnowledgeObject> bs() {
			return _bs;
		}

		List<KnowledgeObject> ds() {
			return _ds;
		}

		List<KnowledgeObject> es() {
			return _es;
		}

		/** All instances of {@link #A_NAME}. */
		List<KnowledgeObject> as() {
			return Stream.of(_bs, _cs, _ds, _es, _others).flatMap(List::stream).collect(Collectors.toList());
		}

		Data inRevision(Revision revision) {
			Data result = new Data();
			copy(revision, _bs, result._bs);
			copy(revision, _cs, result._cs);
			copy(revision, _ds, result._ds);
			copy(revision, _es, result._es);
			copy(revision, _others, result._others);
			copy(revision, _links, result._links);
			return result;
		}

		@SuppressWarnings("unchecked")
		private static <T extends KnowledgeItem> void copy(Revision revision, List<T> source, List<T> target) {
			for (T item : source) {
				target.add((T) HistoryUtils.getKnowledgeItem(revision, item));
			}
		}

		Set<Object> sources(Predicate<KnowledgeAssociation> filter) {
			return _links.stream().filter(filter).map(KnowledgeAssociation::getSourceObject)
				.collect(Collectors.toSet());
		}

		static Set<Object> values(List<KnowledgeObject> objects, Predicate<KnowledgeObject> filter, String attribute) {
			return objects.stream().filter(filter).map(o -> o.getAttributeValue(attribute))
				.collect(Collectors.toCollection(HashSet::new));
		}
	}

	/**
	 * A condition for the objects of a set and its counterpart in Java.
	 */
	private record Condition(SetExpression base, Function<Data, List<KnowledgeObject>> objects, Expression test,
			Function<Data, Predicate<KnowledgeObject>> expected) {

		Set<KnowledgeObject> expected(Data data, boolean result) {
			Predicate<KnowledgeObject> predicate = expected().apply(data);
			return objects().apply(data).stream().filter(o -> predicate.test(o) == result)
				.collect(Collectors.toSet());
		}

		Expression expr() {
			return deepClone(test());
		}

		SetExpression filtered(Expression filter) {
			return filter(deepClone(base()), filter);
		}

		/** Queries for the objects that fulfill the condition. */
		Map<String, SetExpression> positive() {
			Map<String, SetExpression> result = new LinkedHashMap<>();
			result.put("test", filtered(expr()));
			result.put("not not", filtered(not(not(expr()))));
			result.put("is true", filtered(eqBinary(expr(), literal(true))));
			result.put("not is false", filtered(not(eqBinary(expr(), literal(false)))));
			result.put("(not) is false", filtered(eqBinary(not(expr()), literal(false))));
			return result;
		}

		/** Queries for the objects that do not fulfill the condition. */
		Map<String, SetExpression> negative() {
			Map<String, SetExpression> result = new LinkedHashMap<>();
			result.put("not", filtered(not(expr())));
			result.put("not not not", filtered(not(not(not(expr())))));
			result.put("is false", filtered(eqBinary(expr(), literal(false))));
			result.put("false is", filtered(eqBinary(literal(false), expr())));
			result.put("not is true", filtered(not(eqBinary(expr(), literal(true)))));
			result.put("(not) is true", filtered(eqBinary(not(expr()), literal(true))));
			return result;
		}
	}

	/**
	 * A set, a value that is searched in the set and their counterparts in Java.
	 */
	private record Variant(SetExpression base, Function<Data, List<KnowledgeObject>> objects,
			Expression context, Function<KnowledgeObject, Object> value,
			SetExpression set, Function<Data, Set<Object>> members) {

		Expression inSetExpr() {
			return inSet(deepClone(context()), deepClone(set()));
		}

		Condition condition() {
			return new Condition(base(), objects(), inSetExpr(), data -> {
				Set<Object> members = members().apply(data);
				return o -> {
					Object value = value().apply(o);
					// The null value is not part of a set.
					return value != null && members.contains(value);
				};
			});
		}

		Set<KnowledgeObject> expected(Data data, boolean contained) {
			return condition().expected(data, contained);
		}
	}

	private Data _data;

	private int _nextId;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_data = new Data();
		_nextId = 0;
	}

	@Override
	protected void tearDown() throws Exception {
		_data = null;
		super.tearDown();
	}

	private KnowledgeAssociation link(KnowledgeObject source, KnowledgeObject dest, String attr) {
		KnowledgeAssociation link = newAB(source, dest);
		link.setAttributeValue(AB1_NAME, attr);
		_data._links.add(link);
		return link;
	}

	private void createLinks(KnowledgeObject source, int kinds) {
		List<KnowledgeObject> ds = _data._ds;
		int offset = _nextId++;
		if ((kinds & 1) != 0) {
			// More than one link for the attribute.
			link(source, ds.get(offset % ds.size()), X);
			link(source, ds.get((offset + 1) % ds.size()), X);
		}
		if ((kinds & 2) != 0) {
			link(source, ds.get((offset + 1) % ds.size()), Y);
		}
		if ((kinds & 4) != 0) {
			link(source, ds.get((offset + 2) % ds.size()), null);
		}
	}

	private void createData() {
		Transaction tx = begin();
		String[] values = { "v", "w", null };
		for (int n = 0; n < 6; n++) {
			KnowledgeObject d = newD("d" + n);
			d.setAttributeValue(A2_NAME, values[(n + 1) % 3]);
			d.setAttributeValue(D1_NAME, values[n % 3]);
			d.setAttributeValue(D2_NAME, n % 2 == 0 ? "b" + n : null);
			_data._ds.add(d);
		}
		for (int n = 0; n < 6; n += 2) {
			_data._ds.get(n).setAttributeValue(REF1, _data._ds.get((n + 1) % 6));
		}
		KnowledgeObject other = kb().createKnowledgeObject(D_OVERRIDE_NAME);
		other.setAttributeValue(A1_NAME, "other");
		_data._others.add(other);
		for (int n = 0; n < 16; n++) {
			KnowledgeObject b = newB("b" + n);
			b.setAttributeValue(A2_NAME, values[n % 3]);
			b.setAttributeValue(B1_NAME, n % 5 == 0 ? null : "b" + (n % 7));
			b.setAttributeValue(FLEX, values[(n / 2) % 3]);
			_data._bs.add(b);
			createLinks(b, n);
		}
		for (int n = 0; n < 8; n++) {
			KnowledgeObject c = newC("c" + n);
			c.setAttributeValue(A2_NAME, values[n % 3]);
			_data._cs.add(c);
			createLinks(c, n);
		}
		for (int n = 0; n < 12; n++) {
			KnowledgeObject e = newE("e" + n);
			e.setAttributeValue(A2_NAME, values[n % 3]);
			e.setAttributeValue(REF1, n % 4 == 0 ? null : _data._ds.get(n % 6));
			e.setAttributeValue(REF2, n % 5 == 0 ? null : n % 5 == 1 ? other : _data._ds.get((n * 2 + 1) % 6));
			_data._es.add(e);
		}
		commit(tx);
	}

	private void modifyData() {
		Transaction tx = begin();
		for (int n = 0; n < _data._links.size(); n += 2) {
			KnowledgeAssociation link = _data._links.get(n);
			link.setAttributeValue(AB1_NAME, X.equals(link.getAttributeValue(AB1_NAME)) ? Y : X);
		}
		for (int n = _data._links.size() - 1; n > 0; n -= 3) {
			_data._links.remove(n).delete();
		}
		for (int n = 0; n < _data._es.size(); n++) {
			KnowledgeObject e = _data._es.get(n);
			e.setAttributeValue(REF1, n % 3 == 0 ? null : _data._ds.get((n + 2) % 6));
		}
		commit(tx);
	}

	// The variants.

	private static boolean eq(KnowledgeItem item, String attribute, Object value) {
		return Objects.equals(item.getAttributeValue(attribute), value);
	}

	private static Predicate<KnowledgeAssociation> attr(String value) {
		return l -> eq(l, AB1_NAME, value);
	}

	private static Expression attrEq(String value) {
		return eqBinary(attribute(AB_NAME, AB1_NAME), literal(value));
	}

	private static SetExpression dsWithD1(String value) {
		return filter(allOf(D_NAME), eqBinary(attribute(D_NAME, D1_NAME), literal(value)));
	}

	private static SetExpression sourcesOf(Expression linkFilter) {
		return map(filter(allOf(AB_NAME), linkFilter), source());
	}

	/** All objects of the given type including its sub-types with the value "v". */
	private static SetExpression withA2V(String type) {
		return filter(anyOf(type), eqBinary(attribute(A_NAME, A2_NAME), literal("v")));
	}

	private static Variant objects(SetExpression set, Function<Data, Set<Object>> members) {
		return new Variant(allOf(B_NAME), Data::bs, context(), b -> b, set, members);
	}

	private static Set<Object> toObjects(Stream<? extends Object> stream) {
		return stream.collect(Collectors.toSet());
	}

	private static Map<String, Variant> variants() {
		Map<String, Variant> result = new LinkedHashMap<>();

		result.put("filtered and mapped",
			objects(sourcesOf(attrEq(X)), d -> d.sources(attr(X))));
		result.put("mapped only",
			objects(map(allOf(AB_NAME), source()), d -> d.sources(l -> true)));
		result.put("filtered for null",
			objects(sourcesOf(isNull(attribute(AB_NAME, AB1_NAME))), d -> d.sources(attr(null))));
		result.put("filtered for disjunction",
			objects(sourcesOf(or(attrEq(X), attrEq(Y))), d -> d.sources(attr(X).or(attr(Y)))));
		result.put("filtered with negation",
			objects(sourcesOf(not(attrEq(X))), d -> d.sources(attr(X).negate())));
		result.put("filtered only",
			objects(filter(allOf(B_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))),
				d -> toObjects(d.bs().stream().filter(b -> eq(b, A2_NAME, "v")))));
		result.put("filtered for flex attribute",
			objects(filter(allOf(B_NAME), eqBinary(flex(MOPrimitive.STRING, FLEX), literal("v"))),
				d -> toObjects(d.bs().stream().filter(b -> eq(b, FLEX, "v")))));
		result.put("filtered for attribute of referenced object",
			objects(
				sourcesOf(and(attrEq(X),
					eval(destination(), and(hasType(D_NAME), eqBinary(attribute(D_NAME, D1_NAME), literal("v")))))),
				d -> d.sources(attr(X).and(l -> eq(l.getDestinationObject(), D1_NAME, "v")))));
		result.put("containing set",
			objects(sourcesOf(and(attrEq(X), inSet(destination(), dsWithD1("v")))),
				d -> d.sources(attr(X).and(l -> eq(l.getDestinationObject(), D1_NAME, "v")))));
		result.put("containing negated set",
			objects(sourcesOf(and(attrEq(X), not(inSet(destination(), dsWithD1("v"))))),
				d -> d.sources(attr(X).and(l -> !eq(l.getDestinationObject(), D1_NAME, "v")))));
		result.put("containing negated set of links",
			objects(sourcesOf(and(attrEq(Y), not(inSet(source(), sourcesOf(attrEq(X)))))),
				d -> {
					Set<Object> xSources = d.sources(attr(X));
					return d.sources(attr(Y).and(l -> !xSources.contains(l.getSourceObject())));
				}));
		result.put("containing disjunction of sets",
			objects(
				sourcesOf(or(inSet(destination(), dsWithD1("v")), not(inSet(source(), sourcesOf(attrEq(X)))))),
				d -> {
					Set<Object> xSources = d.sources(attr(X));
					return d.sources(l -> eq(l.getDestinationObject(), D1_NAME, "v")
						|| !xSources.contains(l.getSourceObject()));
				}));
		result.put("three levels",
			objects(
				filter(allOf(B_NAME),
					not(inSet(filter(allOf(B_NAME),
						not(inSet(sourcesOf(and(attrEq(X), not(inSet(destination(), dsWithD1("w"))))))))))),
				d -> d.sources(attr(X).and(l -> !eq(l.getDestinationObject(), D1_NAME, "w")))));
		result.put("literal set in set",
			objects(sourcesOf(inSet(attribute(AB_NAME, AB1_NAME), setLiteral(Arrays.asList(X, "z")))),
				d -> d.sources(attr(X))));
		result.put("union",
			objects(union(sourcesOf(attrEq(X)), sourcesOf(isNull(attribute(AB_NAME, AB1_NAME)))),
				d -> d.sources(attr(X).or(attr(null)))));
		result.put("intersection",
			objects(intersection(sourcesOf(attrEq(X)), sourcesOf(attrEq(Y))),
				d -> {
					Set<Object> members = d.sources(attr(X));
					members.retainAll(d.sources(attr(Y)));
					return members;
				}));
		result.put("substraction",
			objects(substraction(sourcesOf(attrEq(X)), sourcesOf(attrEq(Y))),
				d -> {
					Set<Object> members = d.sources(attr(X));
					members.removeAll(d.sources(attr(Y)));
					return members;
				}));
		result.put(EMPTY_SET, objects(none(), d -> Collections.emptySet()));

		result.put("polymorphic objects",
			new Variant(anyOf(A_NAME), Data::as, context(), a -> a, sourcesOf(attrEq(X)), d -> d.sources(attr(X))));
		result.put("polymorphic set",
			objects(filter(anyOf(B_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))),
				d -> toObjects(d.bs().stream().filter(b -> eq(b, A2_NAME, "v")))));
		result.put("polymorphic objects in polymorphic set",
			new Variant(anyOf(A_NAME), Data::as, context(), a -> a, withA2V(A_NAME),
				d -> toObjects(d.as().stream().filter(a -> eq(a, A2_NAME, "v")))));
		result.put("polymorphic objects in polymorphic set of a sub-type",
			new Variant(anyOf(A_NAME), Data::as, context(), a -> a, withA2V(B_NAME),
				d -> toObjects(Stream.concat(d.bs().stream(), d._cs.stream()).filter(a -> eq(a, A2_NAME, "v")))));
		result.put("polymorphic objects in monomorphic set",
			new Variant(anyOf(A_NAME), Data::as, context(), a -> a, dsWithD1("v"),
				d -> toObjects(d.ds().stream().filter(o -> eq(o, D1_NAME, "v")))));
		result.put("polymorphic objects in union",
			new Variant(anyOf(A_NAME), Data::as, context(), a -> a, union(dsWithD1("v"), sourcesOf(attrEq(X))),
				d -> {
					Set<Object> members = d.sources(attr(X));
					d.ds().stream().filter(o -> eq(o, D1_NAME, "v")).forEach(members::add);
					return members;
				}));
		Function<Data, List<KnowledgeObject>> sources =
			d -> d.sources(attr(X)).stream().map(o -> (KnowledgeObject) o).collect(Collectors.toList());
		result.put("referenced polymorphic objects in polymorphic set",
			new Variant(sourcesOf(attrEq(X)), sources, context(), a -> a, withA2V(A_NAME),
				d -> toObjects(d.as().stream().filter(a -> eq(a, A2_NAME, "v")))));
		result.put(OTHER_TYPES,
			new Variant(sourcesOf(attrEq(X)), sources, context(), a -> a, dsWithD1("v"),
				d -> toObjects(d.ds().stream().filter(o -> eq(o, D1_NAME, "v")))));
		result.put("union in monomorphic set",
			new Variant(union(allOf(B_NAME), allOf(D_NAME)),
				d -> Stream.concat(d.bs().stream(), d.ds().stream()).collect(Collectors.toList()), context(), a -> a,
				dsWithD1("v"), d -> toObjects(d.ds().stream().filter(o -> eq(o, D1_NAME, "v")))));
		result.put("polymorphic reference in polymorphic set",
			new Variant(allOf(E_NAME), Data::es, reference(E_NAME, REF2), e -> e.getAttributeValue(REF2),
				withA2V(A_NAME), d -> toObjects(d.as().stream().filter(a -> eq(a, A2_NAME, "v")))));
		result.put("polymorphic objects in polymorphic set containing a polymorphic set",
			new Variant(anyOf(A_NAME), Data::as, context(), a -> a,
				filter(anyOf(A_NAME), not(inSet(withA2V(A_NAME)))),
				d -> toObjects(d.as().stream().filter(a -> !eq(a, A2_NAME, "v")))));
		result.put("simple values of polymorphic set",
			new Variant(allOf(D_NAME), Data::ds, attribute(D_NAME, D2_NAME), d -> d.getAttributeValue(D2_NAME),
				map(filter(anyOf(B_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))),
					attribute(A_NAME, A1_NAME)),
				d -> Data.values(d.bs(), b -> eq(b, A2_NAME, "v"), A1_NAME)));

		// References that may be null in the set.
		Function<Data, Set<Object>> ref2Values = d -> Data.values(d.es(), e -> eq(e, A2_NAME, "v"), REF2);
		SetExpression ref2Set =
			map(filter(allOf(E_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))), reference(E_NAME, REF2));
		result.put("set with null reference",
			new Variant(allOf(D_NAME), Data::ds, context(), d -> d, ref2Set, ref2Values));
		result.put("unfiltered set with null reference",
			new Variant(allOf(D_NAME), Data::ds, context(), d -> d, map(allOf(E_NAME), reference(E_NAME, REF2)),
				d -> Data.values(d.es(), e -> true, REF2)));
		result.put("null reference in set with null reference",
			new Variant(allOf(E_NAME), Data::es, reference(E_NAME, REF1), e -> e.getAttributeValue(REF1),
				ref2Set, ref2Values));
		result.put("null reference in set of objects",
			new Variant(allOf(E_NAME), Data::es, reference(E_NAME, REF1), e -> e.getAttributeValue(REF1),
				dsWithD1("v"), d -> toObjects(d.ds().stream().filter(o -> eq(o, D1_NAME, "v")))));

		// Sets of computed values.
		result.put("identifiers",
			new Variant(allOf(B_NAME), Data::bs, identifier(context()), b -> b.getObjectName(),
				map(filter(allOf(B_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))), identifier(context())),
				d -> toObjects(d.bs().stream().filter(b -> eq(b, A2_NAME, "v")).map(b -> b.getObjectName()))));
		result.put("identifiers of referenced objects",
			new Variant(allOf(B_NAME), Data::bs, identifier(context()), b -> b.getObjectName(),
				map(filter(allOf(AB_NAME), attrEq(X)), identifier(source())),
				d -> toObjects(d.sources(attr(X)).stream().map(b -> ((KnowledgeObject) b).getObjectName()))));

		// Sets of simple values.
		result.put("simple values",
			new Variant(allOf(B_NAME), Data::bs, attribute(A_NAME, A1_NAME), b -> b.getAttributeValue(A1_NAME),
				map(dsWithD1("v"), attribute(D_NAME, D2_NAME)),
				d -> Data.values(d.ds(), o -> eq(o, D1_NAME, "v"), D2_NAME)));
		result.put("null value in set of simple values with null",
			new Variant(allOf(B_NAME), Data::bs, attribute(B_NAME, B1_NAME), b -> b.getAttributeValue(B1_NAME),
				map(dsWithD1("v"), attribute(D_NAME, D2_NAME)),
				d -> Data.values(d.ds(), o -> eq(o, D1_NAME, "v"), D2_NAME)));
		result.put("simple values of referenced objects",
			new Variant(allOf(B_NAME), Data::bs, attribute(B_NAME, B1_NAME), b -> b.getAttributeValue(B1_NAME),
				map(filter(allOf(E_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("w"))),
					attribute(reference(E_NAME, REF1), D_NAME, D2_NAME)),
				d -> toObjects(d.es().stream().filter(e -> eq(e, A2_NAME, "w"))
					.map(e -> (KnowledgeItem) e.getAttributeValue(REF1)).filter(Objects::nonNull)
					.map(o -> o.getAttributeValue(D2_NAME)).filter(Objects::nonNull))));
		return result;
	}

	// The conditions without a searched set.

	private static KnowledgeItem ref(KnowledgeItem item, String reference) {
		return item == null ? null : (KnowledgeItem) item.getAttributeValue(reference);
	}

	private static Condition es(Expression test, Predicate<KnowledgeObject> expected) {
		return new Condition(allOf(E_NAME), Data::es, test, d -> expected);
	}

	private static boolean hasTypeD(KnowledgeItem item) {
		return item != null && item.tTable().getName().equals(D_NAME);
	}

	/** Tests for the type of a referenced object, where the reference may be empty. */
	private static Map<String, Condition> typeConditions() {
		Map<String, Condition> result = new LinkedHashMap<>();
		Map<String, Expression> contexts = new LinkedHashMap<>();
		Map<String, Function<KnowledgeItem, KnowledgeItem>> values = new HashMap<>();
		contexts.put("monomorphic", reference(E_NAME, REF1));
		values.put("monomorphic", e -> ref(e, REF1));
		contexts.put("polymorphic", reference(E_NAME, REF2));
		values.put("polymorphic", e -> ref(e, REF2));
		contexts.put("two steps", reference(reference(E_NAME, REF1), D_NAME, REF1));
		values.put("two steps", e -> ref(ref(e, REF1), REF1));
		contexts.put("two steps with eval", eval(reference(E_NAME, REF1), reference(D_NAME, REF1)));
		values.put("two steps with eval", e -> ref(ref(e, REF1), REF1));

		for (Map.Entry<String, Expression> context : contexts.entrySet()) {
			String name = context.getKey() + ": ";
			Expression expr = context.getValue();
			Function<KnowledgeItem, KnowledgeItem> value = values.get(context.getKey());

			result.put(name + "hasType", es(hasType(deepClone(expr), D_NAME), e -> hasTypeD(value.apply(e))));
			result.put(name + "hasType in eval",
				es(eval(deepClone(expr), hasType(D_NAME)), e -> hasTypeD(value.apply(e))));
			result.put(name + "not hasType in eval",
				es(eval(deepClone(expr), not(hasType(D_NAME))), e -> !hasTypeD(value.apply(e))));
			result.put(name + "in allOf",
				es(inSet(deepClone(expr), allOf(D_NAME)), e -> hasTypeD(value.apply(e))));
			result.put(name + "hasType of other type", es(hasType(deepClone(expr), B_NAME), e -> false));
			result.put(name + "instanceOf",
				es(instanceOf(deepClone(expr), D_NAME), e -> value.apply(e) != null));
			result.put(name + "instanceOf super type",
				es(instanceOf(deepClone(expr), A_NAME), e -> value.apply(e) != null));
			result.put(name + "in anyOf",
				es(inSet(deepClone(expr), anyOf(A_NAME)), e -> value.apply(e) != null));
			result.put(name + "hasType and attribute",
				es(and(hasType(deepClone(expr), D_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))),
					e -> hasTypeD(value.apply(e)) && eq(e, A2_NAME, "v")));
		}
		return result;
	}

	/** Tests for literal values and parameters, where the tested value may be <code>null</code>. */
	private static Map<String, Condition> valueConditions(Data data) {
		Map<String, Condition> result = new LinkedHashMap<>();
		Expression a2 = attribute(A_NAME, A2_NAME);
		List<KnowledgeObject> some = data._ds.subList(0, 2);

		result.put("equal to literal", es(eqBinary(a2, literal("v")), e -> eq(e, A2_NAME, "v")));
		result.put("in literals",
			es(inSet(a2, setLiteral(STRINGS)), e -> eq(e, A2_NAME, "v")));
		result.put("in parameter", es(inSet(a2, setParam(STRINGS_PARAM)), e -> eq(e, A2_NAME, "v")));
		result.put("flex attribute in literals",
			new Condition(allOf(B_NAME), Data::bs, inSet(flex(MOPrimitive.STRING, FLEX), setLiteral(Arrays.asList("v"))),
				d -> b -> eq(b, FLEX, "v")));
		result.put("flex attribute in parameter",
			new Condition(allOf(B_NAME), Data::bs, inSet(flex(MOPrimitive.STRING, FLEX), setParam(STRINGS_PARAM)),
				d -> b -> eq(b, FLEX, "v")));
		result.put("attribute of reference in literals",
			es(inSet(attribute(reference(E_NAME, REF1), D_NAME, D1_NAME), setLiteral(Arrays.asList("v"))),
				e -> ref(e, REF1) != null && eq(ref(e, REF1), D1_NAME, "v")));
		result.put("reference in literals",
			es(inSet(reference(E_NAME, REF1), setLiteral(some)), e -> some.contains(ref(e, REF1))));
		result.put("reference in parameter",
			es(inSet(reference(E_NAME, REF1), setParam(OBJECTS_PARAM)), e -> some.contains(ref(e, REF1))));
		result.put("polymorphic objects in literals",
			new Condition(anyOf(A_NAME), Data::as, inSet(setLiteral(some)), d -> some::contains));
		List<KnowledgeObject> mixed = Arrays.asList(data._bs.get(0), data._cs.get(0), data._ds.get(0));
		result.put("polymorphic objects in literals of different types",
			new Condition(anyOf(A_NAME), Data::as, inSet(setLiteral(mixed)), d -> mixed::contains));
		result.put("monomorphic objects in literals of different types",
			new Condition(allOf(B_NAME), Data::bs, inSet(setLiteral(mixed)), d -> mixed::contains));
		result.put("polymorphic objects in parameter",
			new Condition(anyOf(A_NAME), Data::as, inSet(setParam(OBJECTS_PARAM)), d -> some::contains));
		result.put("reference of reference in literals",
			es(inSet(reference(reference(E_NAME, REF1), D_NAME, REF1), setLiteral(data._ds)),
				e -> ref(ref(e, REF1), REF1) != null));
		result.put("reference of reference in parameter",
			es(eval(reference(E_NAME, REF1), inSet(reference(D_NAME, REF1), setParam(OBJECTS_PARAM))),
				e -> some.contains(ref(ref(e, REF1), REF1))));
		result.put("set of objects with literal test",
			new Condition(allOf(B_NAME), Data::bs,
				inSet(sourcesOf(not(inSet(attribute(AB_NAME, AB1_NAME), setLiteral(Arrays.asList(X)))))),
				d -> d.sources(attr(X).negate())::contains));
		return result;
	}

	// The tests.

	private List<ParameterDeclaration> parameters() {
		return params(
			paramDecl(MOCollectionImpl.createCollectionType(MOPrimitive.STRING), STRINGS_PARAM),
			paramDecl(MOCollectionImpl.createCollectionType(type(D_NAME)), OBJECTS_PARAM));
	}

	private RevisionQueryArguments at(Revision revision) {
		return revisionArgs().setRequestedRevision(revision.getCommitNumber())
			.setArguments(arguments());
	}

	/** Values for {@link #parameters()}. */
	private Object[] arguments() {
		return new Object[] { STRINGS, _data._ds.isEmpty() ? _data._ds : _data._ds.subList(0, 2) };
	}

	/**
	 * Checks the SQL that is created for the given expression in the dialects of all databases.
	 */
	private void checkSQL(SetExpression expr) {
		for (DBHelper dialect : DialectSQL.all()) {
			for (boolean fullLoad : new boolean[] { true, false }) {
				DialectSQL.createSQL(dialect, kb(), queryUnresolved(parameters(), deepClone(expr), NO_ORDER),
					fullLoad, arguments());
			}
		}
	}

	private Set<KnowledgeObject> search(SetExpression expr, Revision revision) {
		checkSQL(expr);
		return search(queryUnresolved(parameters(), expr, NO_ORDER), revision);
	}

	private Set<KnowledgeObject> search(RevisionQuery<KnowledgeObject> query, Revision revision) {
		List<KnowledgeObject> result = kb().search(query, at(revision));
		Set<KnowledgeObject> asSet = new HashSet<>(result);
		assertEquals("Duplicates in result.", asSet.size(), result.size());
		return asSet;
	}

	private void assertVariants(Data data, Revision revision) {
		Failures failures = new Failures();
		for (Map.Entry<String, Variant> entry : variants().entrySet()) {
			String name = entry.getKey();
			Variant variant = entry.getValue();
			Condition condition = variant.condition();
			Map<String, SetExpression> positive = condition.positive();
			Map<String, SetExpression> negative = condition.negative();
			if (variant.context().getClass() == context().getClass()) {
				positive.put("intersection", intersection(deepClone(variant.base()), deepClone(variant.set())));
				negative.put("substraction", substraction(deepClone(variant.base()), deepClone(variant.set())));
			}
			failures.check(name, positive, condition.expected(data, true), revision);
			failures.check(name, negative, condition.expected(data, false), revision);
		}
		failures.assertNone();
	}

	private void assertConditions(Map<String, Condition> conditions, Data data, Revision revision) {
		Failures failures = new Failures();
		for (Map.Entry<String, Condition> entry : conditions.entrySet()) {
			String name = entry.getKey();
			Condition condition = entry.getValue();
			failures.check(name, condition.positive(), condition.expected(data, true), revision);
			failures.check(name, condition.negative(), condition.expected(data, false), revision);
		}
		failures.assertNone();
	}

	/**
	 * Collects the wrong results of many queries.
	 */
	private class Failures {
		private final List<String> _messages = new ArrayList<>();

		Failures() {
			super();
		}

		void check(String name, Map<String, SetExpression> queries, Set<KnowledgeObject> expected,
				Revision revision) {
			for (Map.Entry<String, SetExpression> query : queries.entrySet()) {
				try {
					checkSQL(query.getValue());
				} catch (RuntimeException | AssertionError ex) {
					_messages.add(name + ", " + query.getKey() + ": " + ex);
				}
				for (LoadStrategy strategy : LoadStrategy.values()) {
					RevisionQuery<KnowledgeObject> revisionQuery =
						queryUnresolved(parameters(), deepClone(query.getValue()), NO_ORDER);
					revisionQuery.setLoadStrategy(strategy);
					try {
						assertEquals(expected, search(revisionQuery, revision));
					} catch (RuntimeException | AssertionError ex) {
						_messages.add(name + ", " + query.getKey() + ", " + strategy + ": " + ex);
					}
				}
			}
		}

		void assertNone() {
			assertTrue(_messages.size() + " failures:\n" + String.join("\n", _messages), _messages.isEmpty());
		}
	}

	public void testNoLink() {
		Transaction tx = begin();
		KnowledgeObject d = newD("d");
		KnowledgeObject noLink = newB("noLink");
		KnowledgeObject onlyX = newB("onlyX");
		KnowledgeObject onlyOther = newB("onlyOther");
		KnowledgeObject both = newB("both");
		link(onlyX, d, X);
		link(onlyOther, d, Y);
		link(both, d, X);
		link(both, d, Y);
		commit(tx);

		Set<KnowledgeObject> expected = set(noLink, onlyOther);
		assertEquals(expected,
			search(filter(allOf(B_NAME), not(inSet(sourcesOf(attrEq(X))))), Revision.CURRENT));
		assertEquals(expected, search(substraction(allOf(B_NAME), sourcesOf(attrEq(X))), Revision.CURRENT));
		assertEquals(set(onlyX, both),
			search(filter(allOf(B_NAME), inSet(sourcesOf(attrEq(X)))), Revision.CURRENT));
	}

	public void testVariants() {
		createData();
		for (Map.Entry<String, Variant> entry : variants().entrySet()) {
			// Otherwise, the variant tests nothing.
			assertFalse(entry.getKey(), entry.getValue().expected(_data, false).isEmpty());
			assertEquals(entry.getKey(), WITHOUT_MEMBERS.contains(entry.getKey()),
				entry.getValue().expected(_data, true).isEmpty());
		}
		assertVariants(_data, Revision.CURRENT);
	}

	public void testTypeOfReference() {
		createData();
		assertConditions(typeConditions(), _data, Revision.CURRENT);
	}

	public void testLiteralValues() {
		createData();
		assertConditions(valueConditions(_data), _data, Revision.CURRENT);
	}

	/**
	 * Tests that the results of two set tests can be compared.
	 */
	public void testComparedTests() {
		createData();
		Set<Object> x = _data.sources(attr(X));
		Set<Object> y = _data.sources(attr(Y));

		assertBs(b -> x.contains(b) == y.contains(b), () -> eqBinary(inX(), inY()));
		assertBs(b -> x.contains(b) != y.contains(b), () -> not(eqBinary(inX(), inY())));
		assertBs(b -> x.contains(b) != y.contains(b), () -> eqBinary(inX(), not(inY())));
		assertBs(b -> x.contains(b) == eq(b, A2_NAME, "v"), () -> eqBinary(inX(), a2("v")));
		assertBs(b -> !(x.contains(b) && y.contains(b)), () -> eqBinary(and(inX(), inY()), literal(false)));
		assertBs(b -> !x.contains(b) && !y.contains(b), () -> eqBinary(or(inX(), inY()), literal(false)));
		assertBs(b -> x.contains(b) && !y.contains(b), () -> and(inX(), eqBinary(inY(), literal(false))));
		assertBs(b -> true, () -> not(isNull(inX())));
		assertBs(b -> false, () -> isNull(inX()));
	}

	/**
	 * Tests expressions that deliver a boolean value instead of testing something.
	 */
	public void testBooleanValues() {
		Transaction tx = begin();
		KnowledgeObject isTrue = kb().createKnowledgeObject(X_NAME);
		isTrue.setAttributeValue(X1_NAME, true);
		KnowledgeObject isFalse = kb().createKnowledgeObject(X_NAME);
		isFalse.setAttributeValue(X1_NAME, false);
		commit(tx);

		assertXs(set(isTrue), () -> flag());
		assertXs(set(isFalse), () -> not(flag()));
		assertXs(set(isTrue), () -> not(not(flag())));
		assertXs(set(isTrue), () -> and(flag(), eqBinary(flag(), literal(true))));
		assertXs(set(isTrue, isFalse), () -> or(flag(), eqBinary(flag(), literal(false))));
		assertXs(set(isFalse), () -> eqBinary(not(flag()), literal(true)));
		assertXs(set(isTrue, isFalse), () -> eqBinary(and(flag(), literal(true)), flag()));

		for (boolean value : new boolean[] { true, false }) {
			Set<KnowledgeObject> all = set(isTrue, isFalse);
			assertEquals(value ? all : set(), searchWithParam(param("p"), value));
			assertEquals(value ? set() : all, searchWithParam(not(param("p")), value));
			assertEquals(value ? set(isTrue) : set(), searchWithParam(and(param("p"), flag()), value));
		}
	}

	private static Expression flag() {
		return attribute(X_NAME, X1_NAME);
	}

	private void assertXs(Set<KnowledgeObject> expected, Supplier<Expression> filter) {
		assertEquals(expected, search(filter(allOf(X_NAME), filter.get()), Revision.CURRENT));
	}

	private Set<KnowledgeObject> searchWithParam(Expression filter, boolean value) {
		List<ParameterDeclaration> params = params(paramDecl(MOPrimitive.BOOLEAN, "p"));
		SetExpression search = filter(allOf(X_NAME), filter);
		for (DBHelper dialect : DialectSQL.all()) {
			DialectSQL.createSQL(dialect, kb(), queryUnresolved(params, deepClone(search), NO_ORDER), true, value);
		}
		return toSet(kb().search(queryUnresolved(params, search, NO_ORDER), revisionArgs().setArguments(value)));
	}

	/**
	 * Tests a type check whose result is only known for the single types of a polymorphic search on
	 * all branches.
	 */
	public void testTypeCheckOnAllBranches() {
		createData();
		SetExpression search = filter(anyOf(A_NAME), or(inSet(allOf(D_NAME)), a2("v")));
		RevisionQuery<KnowledgeObject> query =
			queryUnresolved(BranchParam.all, RangeParam.complete, NO_QUERY_PARAMETERS, search, NO_ORDER);
		assertEquals(_data.as().stream().filter(a -> hasTypeD(a) || eq(a, A2_NAME, "v")).collect(Collectors.toSet()),
			toSet(kb().search(query)));

		SetExpression compared = filter(anyOf(A_NAME), eqBinary(inSet(allOf(D_NAME)), inSet(withA2V(A_NAME))));
		RevisionQuery<KnowledgeObject> comparedQuery =
			queryUnresolved(BranchParam.all, RangeParam.complete, NO_QUERY_PARAMETERS, compared, NO_ORDER);
		assertEquals(
			_data.as().stream().filter(a -> hasTypeD(a) == eq(a, A2_NAME, "v")).collect(Collectors.toSet()),
			toSet(kb().search(comparedQuery)));
	}

	/**
	 * A set of computed values can also be searched in the history.
	 */
	public void testHistoryQueryWithComputedValues() {
		createData();
		SetExpression set =
			map(filter(allOf(B_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal("v"))), identifier());
		Map<?, ?> actual =
			kb().search(historyQuery(filter(allOf(B_NAME), inSet(identifier(), set))), historyArgs());
		Map<?, ?> expected = kb().search(historyQuery(filter(allOf(B_NAME), a2("v"))), historyArgs());

		assertFalse(expected.isEmpty());
		assertEquals(expected, actual);
	}

	/**
	 * Polymorphic objects can also be searched in a polymorphic set in the history.
	 */
	public void testHistoryQueryWithPolymorphicSet() {
		createData();
		Transaction tx = begin();
		for (KnowledgeObject a : Arrays.asList(_data._bs.get(0), _data._bs.get(1), _data._cs.get(0), _data._es.get(0))) {
			a.setAttributeValue(A2_NAME, eq(a, A2_NAME, "v") ? "w" : "v");
		}
		commit(tx);

		for (String type : Arrays.asList(A_NAME, B_NAME, D_NAME)) {
			Map<?, ?> actual =
				kb().search(historyQuery(filter(anyOf(A_NAME), inSet(withA2V(type)))), historyArgs());
			Map<?, ?> expected = kb().search(historyQuery(withA2V(type)), historyArgs());

			assertFalse(expected.isEmpty());
			assertEquals(expected, actual);
		}
	}

	/**
	 * A set whose declared type has no instance in common with the type of the tested value is an
	 * error in the query.
	 */
	public void testIncompatibleTypes() {
		createData();
		assertIncompatible(filter(allOf(B_NAME), inSet(withA2V(D_NAME))));
		assertIncompatible(filter(anyOf(B_NAME), not(inSet(withA2V(D_NAME)))));
		assertIncompatible(filter(anyOf(B_NAME), inSet(union(withA2V(D_NAME), dsWithD1("v")))));
		assertIncompatible(filter(anyOf(B_NAME), inSet(setLiteral(_data._ds))));
		assertIncompatible(filter(anyOf(B_NAME), inSet(setParam(OBJECTS_PARAM))));
		assertIncompatible(filter(anyOf(B_NAME), inSet(map(withA2V(D_NAME), attribute(A_NAME, A1_NAME)))));

		// The set of all objects of a type is a type check, which is possible for each type.
		assertEquals(Collections.emptySet(),
			search(filter(allOf(B_NAME), inSet(allOf(D_NAME))), Revision.CURRENT));
		assertEquals(new HashSet<>(_data._bs),
			search(filter(allOf(B_NAME), not(inSet(union(allOf(D_NAME), anyOf(E_NAME))))), Revision.CURRENT));
	}

	private void assertIncompatible(SetExpression expr) {
		try {
			search(expr, Revision.CURRENT);
			fail("Incompatible types must be rejected.");
		} catch (AbortExecutionException ex) {
			assertContains("Contains test with incompatible types", ex.getMessage());
		}
	}

	public void testFormerRevision() {
		createData();
		Revision revision = kb().getRevision(kb().getLastRevision());
		Data former = _data.inRevision(revision);
		modifyData();

		assertVariants(former, revision);
		assertVariants(_data, Revision.CURRENT);
	}

	public void testCombinedConditions() {
		createData();
		Set<Object> x = _data.sources(attr(X));
		Set<Object> y = _data.sources(attr(Y));

		assertBs(b -> !x.contains(b) || eq(b, A2_NAME, "v"), () -> or(not(inX()), a2("v")));
		assertBs(b -> !x.contains(b) && eq(b, A2_NAME, "v"), () -> and(not(inX()), a2("v")));
		assertBs(b -> x.contains(b) && !y.contains(b), () -> and(inX(), not(inY())));
		assertBs(b -> !x.contains(b) && !y.contains(b), () -> and(not(inX()), not(inY())));
		assertBs(b -> !x.contains(b) || !y.contains(b), () -> not(and(inX(), inY())));
		assertBs(b -> !x.contains(b) && !y.contains(b), () -> not(or(inX(), inY())));
		assertBs(b -> !x.contains(b) || y.contains(b), () -> not(and(inX(), not(inY()))));
		assertBs(b -> x.contains(b) != y.contains(b),
			() -> or(and(inX(), not(inY())), and(not(inX()), inY())));
	}

	private void assertBs(Predicate<KnowledgeObject> expected, Supplier<Expression> filter) {
		assertEquals(_data._bs.stream().filter(expected).collect(Collectors.toSet()),
			search(filter(allOf(B_NAME), filter.get()), Revision.CURRENT));
	}

	private static Expression inX() {
		return inSet(sourcesOf(attrEq(X)));
	}

	private static Expression inY() {
		return inSet(sourcesOf(attrEq(Y)));
	}

	private static Expression a2(String value) {
		return eqBinary(attribute(A_NAME, A2_NAME), literal(value));
	}

	/**
	 * Tests a negation that is evaluated in the context of a referenced object.
	 */
	public void testNegationInEval() {
		createData();

		Predicate<KnowledgeObject> refV = e -> {
			KnowledgeItem d = (KnowledgeItem) e.getAttributeValue(REF1);
			return d != null && eq(d, D1_NAME, "v");
		};
		Set<KnowledgeObject> notV = _data._es.stream().filter(refV.negate()).collect(Collectors.toSet());
		assertEquals(notV,
			search(filter(allOf(E_NAME), eval(reference(E_NAME, REF1), not(inSet(dsWithD1("v"))))),
				Revision.CURRENT));
		assertEquals(notV,
			search(filter(allOf(E_NAME), not(eval(reference(E_NAME, REF1), inSet(dsWithD1("v"))))),
				Revision.CURRENT));
		assertEquals(_data._es.stream().filter(refV).collect(Collectors.toSet()),
			search(filter(allOf(E_NAME), not(eval(reference(E_NAME, REF1), not(inSet(dsWithD1("v")))))),
				Revision.CURRENT));
	}

	/**
	 * Tests that parameters within the negated set are filled.
	 */
	public void testParameterInSet() {
		createData();

		Expression byParam = eqBinary(attribute(AB_NAME, AB1_NAME), param("p"));
		RevisionQuery<KnowledgeObject> query = queryUnresolved(params(paramDecl(MOPrimitive.STRING, "p")),
			filter(allOf(B_NAME), not(inSet(sourcesOf(byParam)))), NO_ORDER);
		assertEquals(withoutLink(attr(Y)), toSet(kb().search(query, revisionArgs().setArguments(Y))));

		Expression bySetParam = inSet(attribute(AB_NAME, AB1_NAME), setParam("p"));
		RevisionQuery<KnowledgeObject> setQuery =
			queryUnresolved(params(paramDecl(MOCollectionImpl.createCollectionType(MOPrimitive.STRING), "p")),
				filter(allOf(B_NAME), not(inSet(sourcesOf(bySetParam)))), NO_ORDER);
		assertEquals(withoutLink(attr(X).or(attr(Y))),
			toSet(kb().search(setQuery, revisionArgs().setArguments(Arrays.asList(X, Y)))));
	}

	private Set<KnowledgeObject> withoutLink(Predicate<KnowledgeAssociation> links) {
		Set<Object> excluded = _data.sources(links);
		return _data._bs.stream().filter(b -> !excluded.contains(b)).collect(Collectors.toSet());
	}

	public void testOrderAndLimit() {
		createData();

		List<KnowledgeObject> expected = new ArrayList<>(withoutLink(attr(X)));
		expected.sort(Comparator.comparing((KnowledgeObject b) -> (String) b.getAttributeValue(A1_NAME)).reversed());
		assertTrue(expected.size() > 5);

		for (LoadStrategy strategy : LoadStrategy.values()) {
			assertEquals(expected, kb().search(ordered(strategy, RangeParam.complete)));
			assertEquals(expected.subList(0, 1), kb().search(ordered(strategy, RangeParam.first)));
			assertEquals(expected.subList(0, 3),
				kb().search(ordered(strategy, RangeParam.head), revisionArgs().setStopRow(3)));
			assertEquals(expected.subList(2, 5),
				kb().search(ordered(strategy, RangeParam.range), revisionArgs().setStartRow(2).setStopRow(5)));
		}
	}

	private RevisionQuery<KnowledgeObject> ordered(LoadStrategy strategy, RangeParam range) {
		Order order = orderDesc(attribute(A_NAME, A1_NAME));
		RevisionQuery<KnowledgeObject> query =
			queryUnresolved(filter(allOf(B_NAME), not(inSet(sourcesOf(attrEq(X))))), order);
		query.setLoadStrategy(strategy);
		query.setRangeParam(range);
		return query;
	}

	/**
	 * Tests that an object is only compared with set members on its own branch.
	 */
	public void testBranches() {
		if (noMultipleBranches()) {
			// Without branches, there is nothing to test.
			return;
		}
		Transaction tx = begin();
		KnowledgeObject d = newD("d");
		KnowledgeObject b1 = newB("b1");
		KnowledgeObject b2 = newB("b2");
		link(b1, d, X);
		link(b2, d, Y);
		commit(tx);

		Branch branch = kb().createBranch(kb().getTrunk(), kb().getRevision(kb().getLastRevision()), null);
		KnowledgeObject b2OnBranch = (KnowledgeObject) onBranch(branch, (KnowledgeItem) b2);

		Transaction tx2 = begin();
		_data._links.get(0).setAttributeValue(AB1_NAME, Y);
		_data._links.get(1).setAttributeValue(AB1_NAME, X);
		commit(tx2);

		SetExpression search = filter(allOf(B_NAME), not(inSet(sourcesOf(attrEq(X)))));
		RevisionQuery<KnowledgeObject> single = queryUnresolved(deepClone(search));
		assertEquals(list(b1), kb().search(single));
		assertEquals(list(b2OnBranch), kb().search(single, revisionArgs().setRequestedBranch(branch)));

		RevisionQuery<KnowledgeObject> all =
			queryUnresolved(BranchParam.all, RangeParam.complete, NO_QUERY_PARAMETERS, search, NO_ORDER);
		assertEquals(set(b1, b2OnBranch), toSet(kb().search(all)));
	}

	public void testHistoryQueryRejected() {
		createData();
		try {
			kb().search(historyQuery(filter(allOf(B_NAME), not(inSet(sourcesOf(attrEq(X)))))), historyArgs());
			fail("Negated set in history query must be rejected.");
		} catch (IllegalArgumentException ex) {
			assertContains("not in an inSet expression", ex.getMessage());
		}
		try {
			kb().search(historyQuery(filter(allOf(B_NAME), eqBinary(inX(), literal(false)))), historyArgs());
			fail("Compared set test in history query must be rejected.");
		} catch (IllegalArgumentException ex) {
			assertContains("not in an inSet expression", ex.getMessage());
		}
	}

	public static Test suite() {
		return suite(TestNegatedInSet.class);
	}

}
