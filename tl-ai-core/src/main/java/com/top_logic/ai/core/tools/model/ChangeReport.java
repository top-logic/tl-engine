/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.security.ToolChangeSet;
import com.top_logic.ai.core.tools.refusal.messages.MandatoryAttributes;
import com.top_logic.ai.core.tools.refusal.messages.Reason;

/**
 * What a tool changed in the transaction that is open: the objects it created, the ones it changed
 * - each changed attribute with its value before and after - and the ones it deleted.
 *
 * <p>
 * Read from the engine's own bookkeeping of the transaction ({@link ToolChangeSet#pending}), so the
 * report says what the tool did and not what it was meant to do: that is the point of showing it
 * before the user approves a change, and of answering with it after. Taken after the
 * {@link ModelReactions}, it also contains what the handlers of the model changed.
 * </p>
 *
 * <p>
 * Taken while the transaction is still open, because a dry run rolls it back right after and the
 * objects it created are gone with it; a report therefore holds text only. It shows what the
 * principal may see: an object it may discover is named by its identity, also when it may not read
 * it; an attribute the account may not read is named as changed without its values; and an object it
 * may not discover is counted without its identity. An object that a handler created is reported by
 * its type only, see {@link ModelReactions#answerRights(ModelSecurity, KnowledgeBase)}.
 * </p>
 */
public final class ChangeReport {

	/** How many objects are written out one by one; the rest are counted. */
	public static final int MAX_LISTED = 20;

	/** How long a value may be before it is cut. */
	public static final int MAX_VALUE_LENGTH = 80;

	/** What an object the principal may not discover is called in a line of the report. */
	private static final String HIDDEN_OBJECT = "an object your account may not see";

	private final int _created;

	private final int _changed;

	private final int _deleted;

	private final List<String> _lines;

	private final Map<TLObject, List<Reason>> _violations;

	private final Map<TLObject, List<TLStructuredTypePart>> _missing;

	private ChangeReport(int created, int changed, int deleted, List<String> lines,
			Map<TLObject, List<Reason>> violations, Map<TLObject, List<TLStructuredTypePart>> missing) {
		_created = created;
		_changed = changed;
		_deleted = deleted;
		_lines = lines;
		_violations = violations;
		_missing = missing;
	}

	/**
	 * What a transaction already held before a tool wrote, so that a report names the tool's own
	 * changes and not those of an earlier call of the same turn.
	 */
	public static final class Baseline {

		/** A transaction that held nothing - the dry run's own. */
		public static final Baseline NONE = new Baseline(Map.of(), Map.of(), Map.of(), Set.of());

		/** The created objects, each with its identifier, or <code>null</code> if a rule created it. */
		final Map<TLObject, String> _created;

		final Map<TLObject, Map<TLStructuredTypePart, Object>> _values;

		/** Of the created objects, the attributes whose value a reaction set. */
		final Map<TLObject, Set<String>> _concealed;

		final Set<TLObject> _deleted;

		Baseline(Map<TLObject, String> created, Map<TLObject, Map<TLStructuredTypePart, Object>> values,
				Map<TLObject, Set<String>> concealed, Set<TLObject> deleted) {
			_created = created;
			_values = values;
			_concealed = concealed;
			_deleted = deleted;
		}
	}

	/**
	 * Takes the {@link Baseline} of the transaction that is open on this thread.
	 */
	public static Baseline baseline(KnowledgeBase kb) {
		ToolChangeSet pending = ToolChangeSet.pending(kb);
		Map<TLObject, Set<TLStructuredTypePart>> separate = ToolChangeSet.pendingSeparateTableChanges(kb);
		if (pending.isEmpty() && separate.isEmpty()) {
			return Baseline.NONE;
		}
		Map<TLObject, String> created = new LinkedHashMap<>();
		Map<TLObject, Set<String>> concealed = new HashMap<>();
		for (ToolChangeSet.Creation creation : pending.created()) {
			TLObject object = creation.object();
			created.put(object, creation.byRule() ? null : ReadFilter.idOf(object));
			concealed.put(object, Set.copyOf(kb.getConcealedValues(object.tHandle())));
		}
		Set<TLObject> deleted = new HashSet<>(pending.deleted());
		Map<TLObject, Map<TLStructuredTypePart, Object>> values = new HashMap<>();
		Map<TLObject, Set<TLStructuredTypePart>> touched = touched(pending, separate, created.keySet(), deleted);
		created.keySet().forEach(object -> touched.put(object, storedParts(object)));
		touched.forEach((object, parts) -> {
			Map<TLStructuredTypePart, Object> snapshot = new HashMap<>();
			for (TLStructuredTypePart part : parts) {
				snapshot.put(part, snapshot(object.tValue(part)));
			}
			values.put(object, snapshot);
		});
		return new Baseline(created, values, concealed, deleted);
	}

	/**
	 * What the transaction that is open on this thread changed since the given baseline.
	 *
	 * @param before
	 *        What the transaction held before the tool wrote.
	 * @param kb
	 *        The knowledge base whose transaction to read.
	 * @param rights
	 *        The rights of the principal the report is written for.
	 */
	public static ChangeReport since(Baseline before, KnowledgeBase kb, ModelSecurity rights) {
		return since(before, kb, rights, Map.of());
	}

	/**
	 * What the transaction that is open on this thread changed since the given baseline, without what
	 * the tool reports itself.
	 *
	 * @param own
	 *        The objects the tool wrote, each with the attributes the tool reports itself. An object
	 *        in it that the tool created is not reported.
	 *
	 * @see #since(Baseline, KnowledgeBase, ModelSecurity)
	 */
	static ChangeReport since(Baseline before, KnowledgeBase kb, ModelSecurity rights,
			Map<TLObject, ? extends Collection<TLStructuredTypePart>> own) {
		ToolChangeSet now = ToolChangeSet.pending(kb);
		ModelSecurity security = ModelReactions.answerRights(rights, kb);
		ReadFilter filter = ReadFilter.forSecurity(security);
		List<String> changedLines = new ArrayList<>();
		List<String> createdLines = new ArrayList<>();
		List<String> deletedLines = new ArrayList<>();
		Map<TLObject, List<Reason>> violations = new LinkedHashMap<>();

		Set<TLObject> createdNow = new HashSet<>();
		for (ToolChangeSet.Creation creation : now.created()) {
			createdNow.add(creation.object());
		}
		Set<TLObject> deletedNow = new HashSet<>(now.deleted());
		Map<TLObject, Set<TLStructuredTypePart>> touched = touched(now,
			ToolChangeSet.pendingSeparateTableChanges(kb), createdNow, deletedNow);
		// Of an object that an earlier call created, the transaction knows no changes, only the values.
		for (TLObject object : createdNow) {
			if (before._created.containsKey(object)) {
				touched.put(object, storedParts(object));
			}
		}
		int changed = 0;
		for (Map.Entry<TLObject, Set<TLStructuredTypePart>> entry : touched.entrySet()) {
			TLObject object = entry.getKey();
			// The commit checks every object the transaction touched.
			addViolations(violations, object, security);
			Collection<TLStructuredTypePart> reported = own.containsKey(object) ? own.get(object) : Set.of();
			Map<TLStructuredTypePart, Object> earlier = before._values.getOrDefault(object, Map.of());
			List<TLStructuredTypePart> differing = new ArrayList<>();
			Map<TLStructuredTypePart, Object> olds = new LinkedHashMap<>();
			for (TLStructuredTypePart part : entry.getValue()) {
				if (reported.contains(part)) {
					continue;
				}
				Object old = earlier.containsKey(part) ? earlier.get(part)
					: snapshot(kb.withoutModifications(() -> object.tValue(part)));
				if (!Objects.equals(old, snapshot(object.tValue(part)))) {
					differing.add(part);
					olds.put(part, old);
				}
			}
			if (differing.isEmpty()) {
				continue;
			}
			changed++;
			if (changedLines.size() < MAX_LISTED) {
				changedLines.add(changedLine(object, differing, olds, before, kb, security, filter));
			}
		}

		int created = 0;
		for (ToolChangeSet.Creation creation : now.created()) {
			TLObject object = creation.object();
			if (before._created.containsKey(object)) {
				continue;
			}
			addViolations(violations, object, security);
			if (own.containsKey(object)) {
				continue;
			}
			created++;
			if (createdLines.size() < MAX_LISTED) {
				// An object the transaction created is readable by everybody until it is committed,
				// except one that a rule of the application created.
				createdLines.add(!creation.byRule() && security.canDiscover(object)
					? "created " + ReadFilter.identityJson(object)
					: "created " + createdByRule(creation));
			}
		}

		int deleted = 0;
		for (Map.Entry<TLObject, String> earlier : before._created.entrySet()) {
			TLObject object = earlier.getKey();
			if (createdNow.contains(object) || own.containsKey(object)) {
				continue;
			}
			deleted++;
			if (deletedLines.size() < MAX_LISTED) {
				deletedLines.add("deleted " + (earlier.getValue() == null ? HIDDEN_OBJECT : earlier.getValue()));
			}
		}
		for (TLObject object : now.deleted()) {
			if (before._deleted.contains(object) || !isApplicationObject(object, kb)) {
				continue;
			}
			deleted++;
			if (deletedLines.size() < MAX_LISTED) {
				// Deleted in this transaction, so it is only readable as it was before.
				deletedLines.add("deleted " + kb.withoutModifications(
					() -> security.canDiscover(object) ? ReadFilter.identityJson(object) : HIDDEN_OBJECT));
			}
		}

		List<String> lines = new ArrayList<>(changedLines);
		lines.addAll(createdLines);
		lines.addAll(deletedLines);
		if (lines.size() > MAX_LISTED) {
			lines = new ArrayList<>(lines.subList(0, MAX_LISTED));
		}
		int all = changed + created + deleted;
		if (all > lines.size()) {
			lines.add("... and " + (all - lines.size()) + " more objects.");
		}
		Map<TLObject, List<TLStructuredTypePart>> missing = new LinkedHashMap<>();
		for (TLObject object : violations.keySet()) {
			missing.put(object, ObjectConstraints.missing(object, security));
		}
		return new ChangeReport(created, changed, deleted, List.copyOf(lines), violations, missing);
	}

	/**
	 * The attributes changed on objects that exist before and after: those booked as changed, and
	 * those whose values the engine keeps outside the object's own row, a change that went with a
	 * deletion included. An object created or deleted in the transaction is reported as that, not
	 * with its attributes.
	 */
	private static Map<TLObject, Set<TLStructuredTypePart>> touched(ToolChangeSet changes,
			Map<TLObject, Set<TLStructuredTypePart>> separate, Set<TLObject> created, Set<TLObject> deleted) {
		Map<TLObject, Set<TLStructuredTypePart>> result = new LinkedHashMap<>();
		changes.updated().forEach((object, parts) -> result.put(object, new LinkedHashSet<>(parts)));
		separate.forEach((object, parts) -> {
			if (!created.contains(object) && !deleted.contains(object)) {
				result.computeIfAbsent(object, key -> new LinkedHashSet<>()).addAll(parts);
			}
		});
		return result;
	}

	/** The attributes of the given object that are stored, and not computed. */
	private static Set<TLStructuredTypePart> storedParts(TLObject object) {
		return object.tType().getAllParts().stream()
			.filter(part -> !part.isDerived())
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/**
	 * Whether the given deleted object is a business object, and not a link that stored one of
	 * their values: removing a reference deletes such a link, and the change is reported on the
	 * object that held it.
	 */
	private static boolean isApplicationObject(TLObject object, KnowledgeBase kb) {
		if (object.tHandle() instanceof KnowledgeAssociation) {
			return false;
		}
		try {
			return kb.withoutModifications(() -> object.tType() instanceof TLClass);
		} catch (RuntimeException ex) {
			return false;
		}
	}

	/** How an object is named that a rule of the application created. */
	private static String createdByRule(ToolChangeSet.Creation creation) {
		String type = creation.type() == null ? "an object"
			: "an object of type '" + TLModelUtil.qualifiedName(creation.type()) + "'";
		return type + " by a rule of the application; whether your account may see it is decided when it is saved";
	}

	/** Whether the tool changed nothing. */
	public boolean isEmpty() {
		return _created + _changed + _deleted == 0;
	}

	/** What the tool did, counted: e.g. {@code "changed 3 objects, created 1"}. */
	public String summary() {
		if (isEmpty()) {
			return "changed no object";
		}
		List<String> parts = new ArrayList<>();
		if (_changed > 0) {
			parts.add("changed " + objects(_changed));
		}
		if (_created > 0) {
			parts.add("created " + objects(_created));
		}
		if (_deleted > 0) {
			parts.add("deleted " + objects(_deleted));
		}
		return String.join(", ", parts);
	}

	/** One line per object, at most {@link #MAX_LISTED} of them and a count of the rest. */
	public List<String> lines() {
		return _lines;
	}

	/**
	 * The model's constraints the changed and created objects violate: why the commit would refuse
	 * the change, each naming object and attribute beside the application's message. A violation at an
	 * object or an attribute the principal may not see names neither the object nor the message.
	 */
	public List<Reason> violations() {
		return _violations.values().stream().flatMap(List::stream).toList();
	}

	/**
	 * The {@link #violations()} by the object that violates the constraint.
	 */
	Map<TLObject, List<Reason>> violationsByObject() {
		return _violations;
	}

	/**
	 * The mandatory attributes that are empty at an object that violates a constraint, by the type of the
	 * object. An attribute that the principal may not read is not listed.
	 */
	public List<MandatoryAttributes> mandatory() {
		return mandatory(object -> true);
	}

	/**
	 * The {@link #mandatory()} attributes of the objects the given filter accepts.
	 */
	List<MandatoryAttributes> mandatory(Predicate<TLObject> filter) {
		Map<TLStructuredType, Set<String>> missing = new LinkedHashMap<>();
		_missing.forEach((object, parts) -> {
			if (filter.test(object)) {
				for (TLStructuredTypePart part : parts) {
					missing.computeIfAbsent(object.tType(), key -> new LinkedHashSet<>()).add(part.getName());
				}
			}
		});
		return missing.entrySet().stream()
			.map(entry -> MandatoryAttributes.create()
				.setType(TLModelUtil.qualifiedName(entry.getKey()))
				.setAttributes(List.copyOf(entry.getValue())))
			.toList();
	}

	private static String objects(int count) {
		return count + (count == 1 ? " object" : " objects");
	}

	/**
	 * One changed object, each attribute with its value before and after.
	 *
	 * <p>
	 * A value before the transaction is shown as it was then - in the committed view, where an object
	 * the transaction deleted still exists and can be named. A report never fails the change it
	 * describes: a value that cannot be shown is left out, and the attribute is named without it.
	 * </p>
	 */
	private static String changedLine(TLObject object, List<TLStructuredTypePart> differing,
			Map<TLStructuredTypePart, Object> olds, Baseline baseline, KnowledgeBase kb,
			ModelSecurity security, ReadFilter filter) {
		Map<TLStructuredTypePart, Object> earlier = baseline._values.getOrDefault(object, Map.of());
		Set<String> concealedBefore = baseline._concealed.getOrDefault(object, Set.of());
		Set<String> concealed = kb.getConcealedValues(object.tHandle());
		try {
			if (!security.canDiscover(object)) {
				return "changed " + HIDDEN_OBJECT;
			}
			List<String> values = new ArrayList<>();
			for (TLStructuredTypePart part : differing) {
				if (concealed.contains(part.getName())) {
					values.add(part.getName() + " " + ObjectEditTool.CHANGED_BY_RULE);
					continue;
				}
				if (!security.canRead(object, part)) {
					values.add(part.getName() + " (your account may not read it)");
					continue;
				}
				Object old = olds.get(part);
				String before;
				try {
					before = concealedBefore.contains(part.getName()) ? "(not shown)" : earlier.containsKey(part) ? text(AttributeValues.echo(part, old, filter))
						: kb.withoutModifications(() -> text(AttributeValues.echo(part, old, filter)));
				} catch (RuntimeException ex) {
					before = "(not shown)";
				}
				String after;
				try {
					after = text(AttributeValues.echo(part, snapshot(object.tValue(part)), filter));
				} catch (RuntimeException ex) {
					after = "(not shown)";
				}
				values.add(part.getName() + " " + before + " -> " + after);
			}
			return ReadFilter.json(filter.disclose(object)) + ": " + String.join("; ", values);
		} catch (RuntimeException ex) {
			return "changed " + ReadFilter.idOf(object);
		}
	}

	private static void addViolations(Map<TLObject, List<Reason>> result, TLObject object, ModelSecurity security) {
		List<Reason> problems = ObjectConstraints.violations(object, security);
		if (problems.isEmpty()) {
			return;
		}
		if (security.canDiscover(object)) {
			Object identity = ReadFilter.forSecurity(security).disclose(object);
			for (Reason problem : problems) {
				problem.setObject(identity);
			}
		}
		result.put(object, problems);
	}

	/**
	 * A value as the model reads it in one line: texts quoted and cut, objects as their identity.
	 *
	 * @param value
	 *        The value as a {@link ReadFilter} discloses it.
	 */
	public static String text(Object value) {
		if (value == null) {
			return "(empty)";
		}
		if (value instanceof String string) {
			String cut = string.length() > MAX_VALUE_LENGTH ? string.substring(0, MAX_VALUE_LENGTH) + "..." : string;
			return "\"" + cut + "\"";
		}
		if (value instanceof Number number) {
			double asDouble = number.doubleValue();
			if (asDouble == Math.rint(asDouble) && !Double.isInfinite(asDouble) && Math.abs(asDouble) < 1e15) {
				return Long.toString((long) asDouble);
			}
			return String.valueOf(number);
		}
		if (value instanceof Map<?, ?> identity) {
			return ReadFilter.json(identity);
		}
		if (value instanceof Collection<?> many) {
			List<String> items = new ArrayList<>(many.size());
			for (Object item : many) {
				items.add(text(item));
			}
			return items.toString();
		}
		return String.valueOf(value);
	}

	/** A value that does not change when the object does: a list is copied. */
	private static Object snapshot(Object value) {
		if (value instanceof Collection<?> many) {
			return new ArrayList<>(many);
		}
		return value;
	}
}
