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

import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOCollectionImpl;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.BranchParam;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.Order;
import com.top_logic.knowledge.search.RangeParam;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.search.RevisionQuery.LoadStrategy;
import com.top_logic.knowledge.search.RevisionQueryArguments;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;

/**
 * Tests searching objects that are not {@link InSet in a set}.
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

	private static final String FLEX = "flexAttribute";

	private static final String REF1 = REFERENCE_MONO_CUR_GLOBAL_NAME;

	private static final String REF2 = REFERENCE_POLY_CUR_GLOBAL_NAME;

	/**
	 * The objects a query operates on, as seen in a certain revision.
	 */
	private static class Data {
		final List<KnowledgeObject> _bs = new ArrayList<>();

		final List<KnowledgeObject> _cs = new ArrayList<>();

		final List<KnowledgeObject> _ds = new ArrayList<>();

		final List<KnowledgeObject> _es = new ArrayList<>();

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
			return Stream.of(_bs, _cs, _ds, _es).flatMap(List::stream).collect(Collectors.toList());
		}

		Data inRevision(Revision revision) {
			Data result = new Data();
			copy(revision, _bs, result._bs);
			copy(revision, _cs, result._cs);
			copy(revision, _ds, result._ds);
			copy(revision, _es, result._es);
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
	 * A set, a value that is searched in the set and their counterparts in Java.
	 */
	private record Variant(SetExpression base, Function<Data, List<KnowledgeObject>> objects,
			Expression context, Function<KnowledgeObject, Object> value,
			SetExpression set, Function<Data, Set<Object>> members) {

		Expression inSetExpr() {
			return inSet(deepClone(context()), deepClone(set()));
		}

		Set<KnowledgeObject> expected(Data data, boolean contained) {
			Set<Object> members = members().apply(data);
			return objects().apply(data).stream().filter(o -> {
				Object value = value().apply(o);
				// The null value is not part of a set.
				return (value != null && members.contains(value)) == contained;
			}).collect(Collectors.toSet());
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
			e.setAttributeValue(REF2, n % 5 == 0 ? null : _data._ds.get((n * 2 + 1) % 6));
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

	// The tests.

	private static RevisionQueryArguments at(Revision revision) {
		return revisionArgs().setRequestedRevision(revision.getCommitNumber());
	}

	private Set<KnowledgeObject> search(SetExpression expr, Revision revision) {
		return search(queryUnresolved(expr), revision);
	}

	private Set<KnowledgeObject> search(RevisionQuery<KnowledgeObject> query, Revision revision) {
		List<KnowledgeObject> result = kb().search(query, at(revision));
		Set<KnowledgeObject> asSet = new HashSet<>(result);
		assertEquals("Duplicates in result.", asSet.size(), result.size());
		return asSet;
	}

	private void assertVariants(Data data, Revision revision) {
		List<String> failures = new ArrayList<>();
		for (Map.Entry<String, Variant> entry : variants().entrySet()) {
			String name = entry.getKey();
			Variant variant = entry.getValue();
			Set<KnowledgeObject> in = variant.expected(data, true);
			Set<KnowledgeObject> notIn = variant.expected(data, false);

			Map<String, SetExpression> queries = new LinkedHashMap<>();
			queries.put("in", filter(deepClone(variant.base()), variant.inSetExpr()));
			queries.put("not not in", filter(deepClone(variant.base()), not(not(variant.inSetExpr()))));
			queries.put("not in", filter(deepClone(variant.base()), not(variant.inSetExpr())));
			queries.put("not not not in", filter(deepClone(variant.base()), not(not(not(variant.inSetExpr())))));
			if (variant.context().getClass() == context().getClass()) {
				queries.put("substraction", substraction(deepClone(variant.base()), deepClone(variant.set())));
				queries.put("intersection", intersection(deepClone(variant.base()), deepClone(variant.set())));
			}
			for (Map.Entry<String, SetExpression> query : queries.entrySet()) {
				String kind = query.getKey();
				boolean positive = kind.equals("in") || kind.equals("not not in") || kind.equals("intersection");
				for (LoadStrategy strategy : LoadStrategy.values()) {
					RevisionQuery<KnowledgeObject> revisionQuery = queryUnresolved(deepClone(query.getValue()));
					revisionQuery.setLoadStrategy(strategy);
					try {
						assertEquals(positive ? in : notIn, search(revisionQuery, revision));
					} catch (RuntimeException | AssertionError ex) {
						failures.add(name + ", " + kind + ", " + strategy + ": " + ex);
					}
				}
			}
		}
		assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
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
			assertEquals(entry.getKey(), entry.getKey().equals(EMPTY_SET),
				entry.getValue().expected(_data, true).isEmpty());
		}
		assertVariants(_data, Revision.CURRENT);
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
	}

	public static Test suite() {
		return suite(TestNegatedInSet.class);
	}

}
